import math
from django.db import IntegrityError, transaction
from datetime import timedelta, timezone as dt_timezone

from django.utils import timezone
from django.utils.dateparse import parse_datetime
from django.db.models import Avg, Count, F, Q
from rest_framework import status
from rest_framework.decorators import api_view
from rest_framework.response import Response

from api.route_algorithm.briefing import DEFAULT_LANGUAGE
from api.services.blocks import blocked_ids
from api.services.course_leaderboard import course_record, leaderboard
from api.services.language import request_language
from api.services.free_route import free_route_line, validate_path
from api.services.notifications import notify
from api.services.recommendation import POPULAR_DAYS, reason_text, score_routes
from api.services.run_coach import validate_plan, validate_splits
from api.models import Route, RouteReview, RouteRun, RunningGroup, SharedRoute, TemporaryRoute, UserSavedRoute
from api.activity import log_activity, route_line_endpoints


MAX_TITLE_LENGTH = 60
MAX_DESCRIPTION_LENGTH = 300
MAX_COMMENT_LENGTH = 500
SORTS = ("latest", "popular", "rating", "reviews", "recommended")
ROUTE_FILTERS = ("all", "following")
MAX_QUERY_LENGTH = 50
EDITED_AFTER = timedelta(seconds=1)
MAX_CLIENT_ID_LENGTH = 64
MAX_LATE_UPLOAD = timedelta(days=30)
CLOCK_SKEW = timedelta(minutes=5)


def _error(message, code):
    return Response({"status": "error", "message": message}, status=code)


def _auth_required():
    return _error("Authentication required.", status.HTTP_401_UNAUTHORIZED)


def _non_negative_int(value):
    if isinstance(value, bool):
        return None
    try:
        number = int(value)
    except (TypeError, ValueError):
        return None
    return number if number >= 0 else None


def _shared_route_data(shared_route, user, include_route=False, language=DEFAULT_LANGUAGE):
    route = shared_route.route
    start_name, end_name = route.localized_names(language)
    data = {
        "id": shared_route.id,
        "route_id": route.id,
        "title": shared_route.title,
        "description": shared_route.description,
        "shared_by": shared_route.shared_by.username,
        "shared_at": shared_route.shared_at,
        "distance": route.distance,
        "start_name": start_name,
        "end_name": end_name,
        "run_count": shared_route.run_count,
        "review_count": shared_route.review_count,
        "rating_average": (
            round(shared_route.rating_average, 1) if shared_route.rating_average is not None else None
        ),
        "is_mine": user.is_authenticated and shared_route.shared_by_id == user.id,
    }
    if include_route:
        counts = dict(shared_route.reviews.order_by().values_list("rating").annotate(count=Count("id")))
        my_review = shared_route.reviews.filter(user=user).first() if user.is_authenticated else None
        data["briefing"] = route.briefing
        data["route"] = route.route
        data["rating_counts"] = {str(rating): counts.get(rating, 0) for rating in range(1, 6)}
        data["can_review"] = _can_review(user, shared_route)
        data["my_review_id"] = my_review.id if my_review else None
    return data


def _shared_routes(sort="latest"):
    since = timezone.now() - timedelta(days=POPULAR_DAYS)
    shared_routes = SharedRoute.objects.select_related("route", "shared_by").annotate(
        run_count=Count("route__runs", distinct=True),
        recent_runs=Count("route__runs", filter=Q(route__runs__finished_at__gte=since), distinct=True),
        review_count=Count("reviews", distinct=True),
        rating_average=Avg("reviews__rating"),
    )
    if sort == "popular":
        return shared_routes.annotate(popularity=F("recent_runs") + 2 * F("review_count")).order_by(
            "-popularity", "-run_count", "-shared_at"
        )
    if sort == "rating":
        return shared_routes.order_by(F("rating_average").desc(nulls_last=True), "-review_count", "-shared_at")
    if sort == "reviews":
        return shared_routes.order_by("-review_count", "-shared_at")
    return shared_routes.order_by("-shared_at", "-id")


def _parse_origin(params):
    if params.get("lat") is None and params.get("lng") is None:
        return None, None
    try:
        lat = float(params.get("lat"))
        lng = float(params.get("lng"))
    except (TypeError, ValueError):
        return None, "lat and lng must be valid coordinates."
    if not (math.isfinite(lat) and math.isfinite(lng) and -90 <= lat <= 90 and -180 <= lng <= 180):
        return None, "lat and lng must be valid coordinates."
    return (lat, lng), None


def _can_review(user, shared_route):
    if not user.is_authenticated or shared_route.shared_by_id == user.id:
        return False
    return (
        RouteRun.objects.filter(user=user, route_id=shared_route.route_id).exists()
        or UserSavedRoute.objects.filter(user=user, route_id=shared_route.route_id).exists()
    )


def _review_data(review, user):
    return {
        "id": review.id,
        "rating": review.rating,
        "comment": review.comment,
        "author": review.user.username,
        "created_at": review.created_at,
        "edited": review.updated_at - review.created_at > EDITED_AFTER,
        "is_mine": user.is_authenticated and review.user_id == user.id,
    }


def _parse_review(data):
    rating = data.get("rating")
    comment = data.get("comment") or ""
    if isinstance(rating, bool) or not isinstance(rating, int) or not 1 <= rating <= 5:
        return None, None, _error("Rating must be a whole number from 1 to 5.", status.HTTP_400_BAD_REQUEST)
    if not isinstance(comment, str) or len(comment.strip()) > MAX_COMMENT_LENGTH:
        return None, None, _error(
            f"The comment must be {MAX_COMMENT_LENGTH} characters or fewer.",
            status.HTTP_400_BAD_REQUEST,
        )
    return rating, comment.strip(), None


def _run_data(run, saved_route_ids, language=DEFAULT_LANGUAGE):
    route = run.route
    start_name, end_name = route.localized_names(language)
    shared_route = getattr(route, "shared", None)
    return {
        "id": run.id,
        "route_id": route.id,
        "distance_m": run.distance_m,
        "duration_s": run.duration_s,
        "finished_at": run.finished_at,
        "route_distance": route.distance,
        "start_name": start_name,
        "end_name": end_name,
        "shared_route_id": shared_route.id if shared_route else None,
        "shared_title": shared_route.title if shared_route else "",
        "is_saved": route.id in saved_route_ids,
        "source": route.source,
        "route": route.route,
        "kudos_count": getattr(run, "kudos_count", 0),
    }


@api_view(["GET", "POST"])
def route_runs(request):
    if not request.user.is_authenticated:
        return _auth_required()

    if request.method == "GET":
        runs = (
            RouteRun.objects.filter(user=request.user)
            .select_related("route", "route__shared")
            .annotate(kudos_count=Count("kudos", distinct=True))
            .order_by("-finished_at", "-id")
        )
        saved_route_ids = set(UserSavedRoute.objects.filter(user=request.user).values_list("route_id", flat=True))
        data = [_run_data(run, saved_route_ids, request_language(request)) for run in runs]
        return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)

    client_id = request.data.get("client_id")
    if client_id is not None and (not isinstance(client_id, str) or not 0 < len(client_id) <= MAX_CLIENT_ID_LENGTH):
        return _error(f"client_id must be a string of at most {MAX_CLIENT_ID_LENGTH} characters.", status.HTTP_400_BAD_REQUEST)
    if client_id:
        existing = RouteRun.objects.filter(user=request.user, client_id=client_id).first()
        if existing:
            return _recorded_run_response(existing, status.HTTP_200_OK)

    route_id = request.data.get("route_id")
    temporary_route_id = request.data.get("temporary_route_id")
    path = request.data.get("path")
    if sum(1 for value in (route_id, temporary_route_id, path) if value) != 1:
        return _error("Provide one of route_id, temporary_route_id or path.", status.HTTP_400_BAD_REQUEST)

    distance_m = _non_negative_int(request.data.get("distance_m"))
    duration_s = _non_negative_int(request.data.get("duration_s"))
    if distance_m is None or duration_s is None:
        return _error("distance_m and duration_s must be non-negative integers.", status.HTTP_400_BAD_REQUEST)

    plan, error = validate_plan(request.data.get("plan"))
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    splits, error = validate_splits(request.data.get("splits"))
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    off_route_count = _non_negative_int(request.data.get("off_route_count", 0))
    off_route_seconds = _non_negative_int(request.data.get("off_route_seconds", 0))
    if off_route_count is None or off_route_seconds is None:
        return _error("off_route_count and off_route_seconds must be non-negative integers.", status.HTTP_400_BAD_REQUEST)

    if path:
        points, error = validate_path(path)
        if error:
            return _error(error, status.HTTP_400_BAD_REQUEST)
        line, line_distance = free_route_line(points)
        start_name = request.data.get("start_name")
        route = Route.objects.create(
            created_by=request.user,
            distance=line_distance or 1,
            briefing="",
            route=[{"type": "LineString", "coordinates": line}],
            start_name=start_name.strip()[:100] if isinstance(start_name, str) else "",
            source="free",
        )
    elif temporary_route_id:
        try:
            temporary_route = TemporaryRoute.objects.get(
                Q(user=request.user) | Q(user__isnull=True),
                id=temporary_route_id,
            )
        except (TemporaryRoute.DoesNotExist, ValueError):
            return _error("Temporary route not found.", status.HTTP_404_NOT_FOUND)

        with transaction.atomic():
            route = temporary_route.create_route(created_by=request.user)
            if temporary_route.saved_route_id is None:
                temporary_route.saved_route = route
                temporary_route.save(update_fields=["saved_route"])
    else:
        try:
            route = Route.objects.filter(
                Q(shared__isnull=False)
                | Q(usersavedroute__user=request.user)
                | Q(created_by=request.user)
                | Q(groups__members__user=request.user)
                | Q(runs__user=request.user),
                id=route_id,
            ).distinct().get()
        except (Route.DoesNotExist, ValueError):
            return _error("Route not found.", status.HTTP_404_NOT_FOUND)

    group = None
    group_id = request.data.get("group_id")
    if group_id is not None:
        try:
            group = RunningGroup.objects.get(id=group_id, members__user=request.user)
        except (RunningGroup.DoesNotExist, ValueError, TypeError):
            return _error("Group not found.", status.HTTP_404_NOT_FOUND)
        if group.route_id != route.id:
            return _error("This run is not on the group's route.", status.HTTP_400_BAD_REQUEST)

    try:
        with transaction.atomic():
            run = RouteRun.objects.create(
                user=request.user,
                route=route,
                group=group,
                distance_m=distance_m,
                duration_s=duration_s,
                plan=plan,
                splits=splits,
                off_route_count=off_route_count,
                off_route_seconds=off_route_seconds,
                client_id=client_id or None,
            )
    except IntegrityError:
        existing = RouteRun.objects.filter(user=request.user, client_id=client_id).first()
        if existing is None:
            raise
        return _recorded_run_response(existing, status.HTTP_200_OK)
    finished_at = _client_finished_at(request.data.get("finished_at"))
    if finished_at:
        run.finished_at = finished_at
        run.save(update_fields=["finished_at"])
    start, end = route_line_endpoints(route.route)
    log_activity(
        request.user,
        "run_recorded",
        run_id=run.id,
        route_id=route.id,
        temporary_route_id=temporary_route_id,
        free_run=bool(path),
        group_id=group.id if group else None,
        distance_m=distance_m,
        duration_s=duration_s,
        average_pace_s_per_km=round(duration_s * 1000 / distance_m) if distance_m else None,
        average_speed_kmh=round(distance_m * 3.6 / duration_s, 2) if duration_s else None,
        route_distance_m=route.distance,
        start=start,
        end=end,
        splits=splits,
        off_route_count=off_route_count,
        off_route_seconds=off_route_seconds,
    )

    return _recorded_run_response(run, status.HTTP_201_CREATED)


def _client_finished_at(value):
    if not isinstance(value, str):
        return None
    finished_at = parse_datetime(value)
    if finished_at is None:
        return None
    if timezone.is_naive(finished_at):
        finished_at = timezone.make_aware(finished_at, dt_timezone.utc)
    now = timezone.now()
    if finished_at > now + CLOCK_SKEW or finished_at < now - MAX_LATE_UPLOAD:
        return None
    return min(finished_at, now)


def _recorded_run_response(run, code):
    shared_route = SharedRoute.objects.select_related("route").filter(route_id=run.route_id).first()
    return Response(
        {
            "status": "success",
            "data": {
                "id": run.id,
                "route_id": run.route_id,
                "shared_route_id": shared_route.id if shared_route else None,
                "course_record": course_record(run, shared_route.route) if shared_route else None,
            },
        },
        status=code,
    )


@api_view(["GET", "POST"])
def shared_routes_list(request):
    if request.method == "GET":
        sort = request.query_params.get("sort") or "latest"
        if sort not in SORTS:
            return _error(f"sort must be one of: {', '.join(SORTS)}", status.HTTP_400_BAD_REQUEST)
        route_filter = request.query_params.get("filter") or "all"
        if route_filter not in ROUTE_FILTERS:
            return _error(f"filter must be one of: {', '.join(ROUTE_FILTERS)}", status.HTTP_400_BAD_REQUEST)
        shared_routes = _shared_routes(sort)
        blocked = blocked_ids(request.user)
        if blocked:
            shared_routes = shared_routes.exclude(shared_by_id__in=blocked)
        if route_filter == "following":
            if not request.user.is_authenticated:
                return _auth_required()
            shared_routes = shared_routes.filter(shared_by__followers__follower=request.user)
        query = (request.query_params.get("q") or "").strip()[:MAX_QUERY_LENGTH]
        if query:
            shared_routes = shared_routes.filter(
                Q(title__icontains=query)
                | Q(description__icontains=query)
                | Q(route__start_name__icontains=query)
                | Q(route__end_name__icontains=query)
                | Q(route__start_name_en__icontains=query)
                | Q(route__end_name_en__icontains=query)
                | Q(shared_by__username__icontains=query)
            )
        language = request_language(request)
        if sort == "recommended":
            origin, error = _parse_origin(request.query_params)
            if error:
                return _error(error, status.HTTP_400_BAD_REQUEST)
            data = []
            for item in score_routes(list(shared_routes), request.user, origin):
                route_data = _shared_route_data(item["shared_route"], request.user, language=language)
                route_data["distance_from_me_m"] = item["distance_m"]
                route_data["recommend_reason"] = reason_text(item, language)
                data.append(route_data)
            return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)
        data = [_shared_route_data(shared_route, request.user, language=language) for shared_route in shared_routes]
        return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)

    if not request.user.is_authenticated:
        return _auth_required()

    title = request.data.get("title")
    description = request.data.get("description") or ""
    if not isinstance(title, str) or not title.strip():
        return _error("A title is required.", status.HTTP_400_BAD_REQUEST)
    if len(title.strip()) > MAX_TITLE_LENGTH:
        return _error(f"The title must be {MAX_TITLE_LENGTH} characters or fewer.", status.HTTP_400_BAD_REQUEST)
    if not isinstance(description, str) or len(description.strip()) > MAX_DESCRIPTION_LENGTH:
        return _error(
            f"The description must be {MAX_DESCRIPTION_LENGTH} characters or fewer.",
            status.HTTP_400_BAD_REQUEST,
        )

    route_id = request.data.get("route_id")
    temporary_route_id = request.data.get("temporary_route_id")
    if bool(route_id) == bool(temporary_route_id):
        return _error("Provide either route_id or temporary_route_id.", status.HTTP_400_BAD_REQUEST)

    if temporary_route_id:
        try:
            temporary_route = TemporaryRoute.objects.get(
                Q(user=request.user) | Q(user__isnull=True),
                id=temporary_route_id,
            )
        except (TemporaryRoute.DoesNotExist, ValueError, TypeError):
            return _error("Temporary route not found.", status.HTTP_404_NOT_FOUND)
    else:
        try:
            route = Route.objects.get(id=route_id)
        except (Route.DoesNotExist, ValueError, TypeError):
            return _error("Route not found.", status.HTTP_404_NOT_FOUND)
        if not (
            route.created_by_id == request.user.id
            or RouteRun.objects.filter(user=request.user, route=route).exists()
            or UserSavedRoute.objects.filter(user=request.user, route=route).exists()
        ):
            return _error("Run or save this route before sharing it.", status.HTTP_403_FORBIDDEN)

    try:
        with transaction.atomic():
            if temporary_route_id:
                route = temporary_route.create_route(created_by=request.user)
                if temporary_route.saved_route_id is None:
                    temporary_route.saved_route = route
                    temporary_route.save(update_fields=["saved_route"])
            shared_route = SharedRoute.objects.create(
                route=route,
                shared_by=request.user,
                title=title.strip(),
                description=description.strip(),
            )
    except IntegrityError:
        return _error("This route is already shared.", status.HTTP_409_CONFLICT)

    log_activity(request.user, "route_shared", shared_route_id=shared_route.id, route_id=route.id, title=title.strip(), description=description.strip())
    shared_route = _shared_routes().get(id=shared_route.id)
    return Response(
        {"status": "success", "data": _shared_route_data(shared_route, request.user, include_route=True, language=request_language(request))},
        status=status.HTTP_201_CREATED,
    )


@api_view(["GET", "DELETE"])
def shared_routes_detail(request, shared_route_id):
    try:
        shared_route = _shared_routes().get(id=shared_route_id)
    except SharedRoute.DoesNotExist:
        return _error("Shared route not found.", status.HTTP_404_NOT_FOUND)

    if request.method == "GET":
        return Response(
            {"status": "success", "data": _shared_route_data(shared_route, request.user, include_route=True, language=request_language(request))},
            status=status.HTTP_200_OK,
        )

    if not request.user.is_authenticated:
        return _auth_required()
    if shared_route.shared_by_id != request.user.id:
        return _error("Only the person who shared this route can remove it.", status.HTTP_403_FORBIDDEN)

    shared_route.delete()
    return Response({"status": "success", "message": "Shared route removed."}, status=status.HTTP_200_OK)


@api_view(["GET"])
def shared_route_leaderboard(request, shared_route_id):
    shared_route = SharedRoute.objects.select_related("route").filter(id=shared_route_id).first()
    if shared_route is None:
        return _error("Shared route not found.", status.HTTP_404_NOT_FOUND)
    return Response(
        {"status": "success", "data": leaderboard(shared_route.route, request.user)},
        status=status.HTTP_200_OK,
    )


@api_view(["GET", "POST"])
def shared_route_reviews(request, shared_route_id):
    try:
        shared_route = SharedRoute.objects.get(id=shared_route_id)
    except SharedRoute.DoesNotExist:
        return _error("Shared route not found.", status.HTTP_404_NOT_FOUND)

    if request.method == "GET":
        reviews = shared_route.reviews.select_related("user")
        blocked = blocked_ids(request.user)
        if blocked:
            reviews = reviews.exclude(user_id__in=blocked)
        return Response(
            {"status": "success", "data": [_review_data(review, request.user) for review in reviews]},
            status=status.HTTP_200_OK,
        )

    if not request.user.is_authenticated:
        return _auth_required()
    if shared_route.shared_by_id == request.user.id:
        return _error("You can't review a route you shared.", status.HTTP_403_FORBIDDEN)
    if not _can_review(request.user, shared_route):
        return _error("Run or save this route before reviewing it.", status.HTTP_403_FORBIDDEN)

    rating, comment, error = _parse_review(request.data)
    if error:
        return error

    try:
        with transaction.atomic():
            review = RouteReview.objects.create(
                shared_route=shared_route, user=request.user, rating=rating, comment=comment
            )
    except IntegrityError:
        return _error("You already reviewed this route.", status.HTTP_409_CONFLICT)

    notify(shared_route.shared_by, "route_review", actor=request.user, shared_route=shared_route, text=comment)
    log_activity(request.user, "route_reviewed", shared_route_id=shared_route.id, review_id=review.id, rating=rating, comment=comment)
    return Response({"status": "success", "data": _review_data(review, request.user)}, status=status.HTTP_201_CREATED)


@api_view(["PATCH", "DELETE"])
def review_detail(request, review_id):
    if not request.user.is_authenticated:
        return _auth_required()
    try:
        review = RouteReview.objects.select_related("user").get(id=review_id, user=request.user)
    except RouteReview.DoesNotExist:
        return _error("Review not found.", status.HTTP_404_NOT_FOUND)

    if request.method == "DELETE":
        review.delete()
        return Response({"status": "success", "message": "Review deleted."}, status=status.HTTP_200_OK)

    rating, comment, error = _parse_review(request.data)
    if error:
        return error
    review.rating = rating
    review.comment = comment
    review.save(update_fields=["rating", "comment", "updated_at"])
    return Response({"status": "success", "data": _review_data(review, request.user)}, status=status.HTTP_200_OK)


@api_view(["PATCH"])
def run_detail(request, run_id):
    if not request.user.is_authenticated:
        return _auth_required()
    run = RouteRun.objects.filter(id=run_id, user=request.user).first()
    if run is None:
        return _error("Run not found.", status.HTTP_404_NOT_FOUND)
    rating = request.data.get("rating")
    if isinstance(rating, bool) or not isinstance(rating, int) or not 1 <= rating <= 5:
        return _error("Rating must be a whole number from 1 to 5.", status.HTTP_400_BAD_REQUEST)
    run.rating = rating
    run.save(update_fields=["rating"])
    log_activity(request.user, "run_rated", run_id=run.id, rating=rating)
    return Response({"status": "success", "data": {"id": run.id, "rating": run.rating}}, status=status.HTTP_200_OK)
