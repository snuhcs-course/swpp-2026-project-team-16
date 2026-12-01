import json
import os
import secrets
from urllib.parse import quote

from django.db import IntegrityError, transaction
from django.db.models import Q
from django.http import HttpResponse
from django.shortcuts import render
from rest_framework import status
from rest_framework.decorators import api_view, throttle_classes
from rest_framework.response import Response
from rest_framework.throttling import SimpleRateThrottle

from api.models import Route, RouteLink, RouteRun, SharedRoute, TemporaryRoute, UserSavedRoute
from api.services.language import SUPPORTED_LANGUAGES, DEFAULT_LANGUAGE, request_language

TOKEN_BYTES = 8
MAX_TOKEN_ATTEMPTS = 5
MAPS_DIRECTIONS_URL = "https://www.google.com/maps/dir/?api=1"
MAX_MAP_WAYPOINTS = 8
APP_SCHEME = "runtime"
APP_PACKAGE = os.getenv("ANDROID_APP_PACKAGE", "com.example.runtime")

PAGE_TEXT = {
    "ko": {
        "open_app": "RunTime 앱에서 열기",
        "open_maps": "구글 지도에서 보기",
        "hint": "앱이 설치되어 있으면 이 경로를 바로 열고 달릴 수 있어요.",
        "default_title": "RunTime 러닝 경로",
        "not_found": "링크를 찾을 수 없어요.",
    },
    "en": {
        "open_app": "Open in RunTime",
        "open_maps": "View in Google Maps",
        "hint": "With the app installed, the route opens and you can start running it.",
        "default_title": "RunTime running route",
        "not_found": "This link could not be found.",
    },
}


class RouteLinkThrottle(SimpleRateThrottle):
    scope = "route_link"

    def get_cache_key(self, request, view):
        return self.cache_format % {"scope": self.scope, "ident": self.get_ident(request)}


def _error(message, code):
    return Response({"status": "error", "message": message}, status=code)


def _new_token():
    return secrets.token_urlsafe(TOKEN_BYTES)


def _link_for(route):
    existing = RouteLink.objects.filter(route=route).first()
    if existing:
        return existing
    for _ in range(MAX_TOKEN_ATTEMPTS):
        try:
            with transaction.atomic():
                return RouteLink.objects.create(route=route, token=_new_token())
        except IntegrityError:
            existing = RouteLink.objects.filter(route=route).first()
            if existing:
                return existing
    raise IntegrityError("Could not create a unique route link.")


def _user_can_share(user, route):
    if hasattr(route, "shared"):
        return True
    if not user.is_authenticated:
        return False
    return (
        route.created_by_id == user.id
        or UserSavedRoute.objects.filter(user=user, route=route).exists()
        or RouteRun.objects.filter(user=user, route=route).exists()
    )


def _route_from_temporary(request, temporary_route_id):
    owner = Q(user__isnull=True)
    if request.user.is_authenticated:
        owner |= Q(user=request.user)
    try:
        temporary_route = TemporaryRoute.objects.get(owner, id=temporary_route_id)
    except (TemporaryRoute.DoesNotExist, ValueError, TypeError):
        return None
    with transaction.atomic():
        route = temporary_route.create_route(created_by=request.user if request.user.is_authenticated else None)
        if temporary_route.saved_route_id is None:
            temporary_route.saved_route = route
            temporary_route.save(update_fields=["saved_route"])
    return route


@api_view(["POST"])
@throttle_classes([RouteLinkThrottle])
def create_route_link(request):
    route_id = request.data.get("route_id")
    temporary_route_id = request.data.get("temporary_route_id")
    if bool(route_id) == bool(temporary_route_id):
        return _error("Provide either route_id or temporary_route_id.", status.HTTP_400_BAD_REQUEST)

    if temporary_route_id:
        route = _route_from_temporary(request, temporary_route_id)
        if route is None:
            return _error("Temporary route not found.", status.HTTP_404_NOT_FOUND)
    else:
        try:
            route = Route.objects.select_related("shared").get(id=route_id)
        except (Route.DoesNotExist, ValueError, TypeError):
            return _error("Route not found.", status.HTTP_404_NOT_FOUND)
        if not _user_can_share(request.user, route):
            return _error("Route not found.", status.HTTP_404_NOT_FOUND)

    link = _link_for(route)
    return Response(
        {"status": "success", "data": {"token": link.token, "path": f"/r/{link.token}", "route_id": route.id}},
        status=status.HTTP_201_CREATED,
    )


def _route_title(route, language, shared_route=None):
    if shared_route is not None:
        return shared_route.title
    start_name, end_name = route.localized_names(language)
    if start_name and end_name and end_name != start_name:
        return f"{start_name} → {end_name}"
    return start_name or PAGE_TEXT[language]["default_title"]


def _distance_text(meters):
    km = meters / 1000
    return f"{km:.1f}km" if km < 10 else f"{km:.0f}km"


def _link_data(link, language):
    route = link.route
    shared_route = getattr(route, "shared", None)
    start_name, end_name = route.localized_names(language)
    return {
        "token": link.token,
        "route_id": route.id,
        "title": _route_title(route, language, shared_route),
        "distance": route.distance,
        "briefing": route.briefing,
        "start_name": start_name,
        "end_name": end_name,
        "source": route.source,
        "route": route.route,
        "shared_route_id": shared_route.id if shared_route else None,
    }


@api_view(["GET"])
def route_link_detail(request, token):
    link = RouteLink.objects.select_related("route", "route__shared").filter(token=token).first()
    if link is None:
        return _error("Link not found.", status.HTTP_404_NOT_FOUND)
    return Response({"status": "success", "data": _link_data(link, request_language(request))}, status=status.HTTP_200_OK)


def google_maps_url(lines):
    points = [
        point for line in lines or [] for point in line.get("coordinates", [])
        if isinstance(point, (list, tuple)) and len(point) >= 2
    ]
    if len(points) < 2:
        return None
    interior = points[1:-1]
    if len(interior) > MAX_MAP_WAYPOINTS:
        interior = [interior[i * len(interior) // (MAX_MAP_WAYPOINTS + 1)] for i in range(1, MAX_MAP_WAYPOINTS + 1)]

    def lat_lng(point):
        return f"{point[1]:.6f},{point[0]:.6f}"

    url = f"{MAPS_DIRECTIONS_URL}&origin={lat_lng(points[0])}&destination={lat_lng(points[-1])}"
    if interior:
        url += "&waypoints=" + "%7C".join(lat_lng(point) for point in interior)
    return url + "&travelmode=walking"


def _page_language(request):
    language = request.GET.get("language")
    if language in SUPPORTED_LANGUAGES:
        return language
    header = request.headers.get("Accept-Language", "")
    language = header.split(",")[0].split(";")[0].split("-")[0].strip().lower()
    return language if language in SUPPORTED_LANGUAGES else DEFAULT_LANGUAGE


def _intent_url(path, fallback_url):
    url = f"intent://{path}#Intent;scheme={APP_SCHEME};package={APP_PACKAGE};"
    if fallback_url:
        url += f"S.browser_fallback_url={quote(fallback_url, safe='')};"
    return url + "end"


def _render_page(request, *, title, description, route, app_path):
    language = _page_language(request)
    maps_url = google_maps_url(route.route)
    context = {
        "language": language,
        "text": PAGE_TEXT[language],
        "title": title,
        "description": description,
        "distance": _distance_text(route.distance),
        "maps_url": maps_url,
        "app_url": f"{APP_SCHEME}://{app_path}",
        "intent_url": _intent_url(app_path, maps_url),
        "page_url": request.build_absolute_uri(),
    }
    return render(request, "api/route_link.html", context)


def _not_found_page(request):
    language = _page_language(request)
    return HttpResponse(PAGE_TEXT[language]["not_found"], status=404, content_type="text/plain; charset=utf-8")


def route_link_page(request, token):
    link = RouteLink.objects.select_related("route", "route__shared").filter(token=token).first()
    if link is None:
        return _not_found_page(request)
    language = _page_language(request)
    route = link.route
    return _render_page(
        request,
        title=_route_title(route, language, getattr(route, "shared", None)),
        description=route.briefing,
        route=route,
        app_path=f"r/{token}",
    )


def shared_route_page(request, shared_route_id):
    shared_route = SharedRoute.objects.select_related("route").filter(id=shared_route_id).first()
    if shared_route is None:
        return _not_found_page(request)
    return _render_page(
        request,
        title=shared_route.title,
        description=shared_route.description or shared_route.route.briefing,
        route=shared_route.route,
        app_path=f"s/{shared_route_id}",
    )


def asset_links(request):
    fingerprints = [value.strip() for value in os.getenv("ANDROID_APP_CERT_SHA256", "").split(",") if value.strip()]
    statements = [
        {
            "relation": ["delegate_permission/common.handle_all_urls"],
            "target": {"namespace": "android_app", "package_name": APP_PACKAGE, "sha256_cert_fingerprints": fingerprints},
        }
    ] if fingerprints else []
    return HttpResponse(json.dumps(statements), content_type="application/json")
