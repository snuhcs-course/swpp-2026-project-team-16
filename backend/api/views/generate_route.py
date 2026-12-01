from concurrent.futures import ThreadPoolExecutor
from concurrent.futures import TimeoutError as FutureTimeoutError
from django.db import connections, close_old_connections

import requests
from osmnx._errors import InsufficientResponseError, ResponseStatusCodeError
from rest_framework.decorators import api_view
from rest_framework.response import Response
from rest_framework import status

from api.models import TemporaryRoute
from api.route_algorithm.algorithm import create_routes
from api.route_algorithm.briefing import DEFAULT_LANGUAGE, SUPPORTED_LANGUAGES
from api.route_algorithm.classes import GeoJSONPoint
from api.services.place_translation import translate_names
from api.route_algorithm.preferences import MAX_PREFERENCE_TEXT_LENGTH, validate_options
from api.activity import log_activity
from api.services.tmap import PedestrianRouteError


ROUTE_TIMEOUT_SECONDS = 60
TRANSLATION_WAIT_SECONDS = 10
MAX_PLACE_NAME_LENGTH = 100
MAP_UNAVAILABLE_MESSAGE = "Could not load map data. Please try again later."

route_executor = ThreadPoolExecutor(max_workers=4)


def _create_routes_with_connection_cleanup(**kwargs):
    close_old_connections()
    try:
        return create_routes(**kwargs)
    finally:
        # The executor reuses threads, so release the ORM connection after each route task.
        connections.close_all()


def unavailable_response(message):
    return Response(
        {
            "status": "error",
            "message": message,
        },
        status=status.HTTP_503_SERVICE_UNAVAILABLE,
    )


def error_response(message):
    return Response(
        {
            "status": "error",
            "message": message,
        },
        status=status.HTTP_400_BAD_REQUEST,
    )


def parse_place_name(value, name):
    if value is None:
        return "", None

    if not isinstance(value, str):
        return None, f"{name} must be a string"

    value = value.strip()

    if len(value) > MAX_PLACE_NAME_LENGTH:
        return None, f"{name} must be {MAX_PLACE_NAME_LENGTH} characters or fewer"

    return value, None


def parse_point(value, name):
    if not isinstance(value, dict):
        return None, f"{name} must be a GeoJSON Point"

    if value.get("type") != "Point":
        return None, f"{name} must have type Point"

    coordinates = value.get("coordinates")

    if not isinstance(coordinates, list) or len(coordinates) != 2:
        return None, f"{name} coordinates must be [longitude, latitude]"

    longitude, latitude = coordinates

    if isinstance(longitude, bool) or not isinstance(longitude, (int, float)):
        return None, f"{name} longitude must be a number"

    if isinstance(latitude, bool) or not isinstance(latitude, (int, float)):
        return None, f"{name} latitude must be a number"

    if not -180 <= longitude <= 180:
        return None, f"{name} longitude must be between -180 and 180"

    if not -90 <= latitude <= 90:
        return None, f"{name} latitude must be between -90 and 90"

    return GeoJSONPoint(coordinates=(longitude, latitude)), None


@api_view(["POST"])
def generate_route_api(request):
    if not request.user.is_authenticated:
        user = None
    else:
        user = request.user


    starting_point, error = parse_point(request.data.get("starting_point"), "starting_point")

    if error:
        return error_response(error)

    end_point_data = request.data.get("end_point")
    end_point = None

    if end_point_data is not None:
        end_point, error = parse_point(end_point_data, "end_point")

        if error:
            return error_response(error)

    distance = request.data.get("distance")

    if isinstance(distance, bool) or not isinstance(distance, int):
        return Response(
            {
                "status": "error",
                "message": "distance must be an integer",
            },
            status=status.HTTP_400_BAD_REQUEST,
        )

    if distance < 500:
        return Response(
            {
                "status": "error",
                "message": "distance must be at least 500",
            },
            status=status.HTTP_400_BAD_REQUEST,
        )

    variation = request.data.get("variation", 0)
    if isinstance(variation, bool) or not isinstance(variation, int) or not 0 <= variation <= 7:
        return error_response("variation must be an integer from 0 to 7")


    start_name, error = parse_place_name(request.data.get("starting_point_name"), "starting_point_name")

    if error:
        return error_response(error)

    end_name, error = parse_place_name(request.data.get("end_point_name"), "end_point_name")

    if error:
        return error_response(error)

    start_name_ko, error = parse_place_name(request.data.get("starting_point_name_ko"), "starting_point_name_ko")

    if error:
        return error_response(error)

    end_name_ko, error = parse_place_name(request.data.get("end_point_name_ko"), "end_point_name_ko")

    if error:
        return error_response(error)

    language = request.data.get("language", DEFAULT_LANGUAGE)

    if language not in SUPPORTED_LANGUAGES:
        return Response(
            {
                "status": "error",
                "message": f"language must be one of: {', '.join(SUPPORTED_LANGUAGES)}",
            },
            status=status.HTTP_400_BAD_REQUEST,
        )


    preferences = request.data.get("preferences") or []
    error = validate_options(preferences)

    if error:
        return error_response(error)

    preference_text = request.data.get("preference_text") or ""

    if not isinstance(preference_text, str):
        return error_response("preference_text must be a string")

    preference_text = preference_text.strip()

    if len(preference_text) > MAX_PREFERENCE_TEXT_LENGTH:
        return error_response(f"preference_text must be {MAX_PREFERENCE_TEXT_LENGTH} characters or fewer")


    if language == "en":
        names = (start_name_ko or start_name, end_name_ko or end_name, start_name, end_name)
        translation = None
    else:
        names = (start_name, end_name)
        translation = route_executor.submit(translate_names, [start_name, end_name])

    # Call route algorithm

    future = route_executor.submit(
        _create_routes_with_connection_cleanup,
        starting_point=starting_point,
        end_point=end_point,
        distance=distance,
        language=language,
        preferences=preferences,
        preference_text=preference_text,
        variation=variation,
    )

    try:
        routes = future.result(timeout=ROUTE_TIMEOUT_SECONDS)
    except FutureTimeoutError:
        return unavailable_response("Route generation is taking too long. Please try again in a moment.")
    except (PedestrianRouteError, requests.RequestException, InsufficientResponseError, ResponseStatusCodeError):
        return unavailable_response(MAP_UNAVAILABLE_MESSAGE)
    except ValueError as e:
        return error_response(str(e))

    if translation is not None:
        try:
            names = (*names, *translation.result(timeout=TRANSLATION_WAIT_SECONDS))
        except Exception:
            names = (*names, "", "")
    stored_start, stored_end, start_name_en, end_name_en = names

    options = []

    for route in routes:
        temporary_route = TemporaryRoute.objects.create(
            distance=route.distance,
            briefing=route.briefing,
            route=route.to_dict()['route'],
            user=user,
            start_name=stored_start[:MAX_PLACE_NAME_LENGTH],
            end_name=stored_end[:MAX_PLACE_NAME_LENGTH],
            start_name_en=start_name_en[:MAX_PLACE_NAME_LENGTH],
            end_name_en=end_name_en[:MAX_PLACE_NAME_LENGTH],
        )
        options.append({
            "temporary_route_id": temporary_route.id,
            "route": route.to_dict(),
        })

    log_activity(
        request.user,
        "route_generated",
        start=list(starting_point.coordinates),
        end=list(end_point.coordinates) if end_point else None,
        start_name=stored_start,
        end_name=stored_end,
        requested_distance_m=distance,
        preferences=preferences,
        preference_text=preference_text,
        language=language,
        options=[
            {"temporary_route_id": option["temporary_route_id"], "distance_m": option["route"]["distance"]}
            for option in options
        ],
    )


    return Response(
        {
            "status": "success",
            'data': {
                **options[0],
                "options": options,
            }
        }
    )
