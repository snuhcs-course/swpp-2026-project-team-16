from django.db import IntegrityError, transaction
from django.db.models import Count, Exists, OuterRef, Q
from rest_framework import status
from rest_framework.decorators import api_view
from rest_framework.response import Response

from api.models import Block, Follow, Profile, RouteRun, RunKudos
from api.services.blocks import blocked_between, blocked_ids
from api.services.language import request_language
from api.services.notifications import notify
from api.views.profile import get_profile
from api.views.social import _user_summary, avatar_url, followed_ids


DEFAULT_PAGE_SIZE = 20
MAX_PAGE_SIZE = 50
MAX_PATH_POINTS = 120


def _error(message, code):
    return Response({"status": "error", "message": message}, status=code)


def _auth_required():
    return _error("Authentication required.", status.HTTP_401_UNAUTHORIZED)


def _run_not_found():
    return _error("Run not found.", status.HTTP_404_NOT_FOUND)


def shares_runs(user):
    return get_profile(user).share_runs


def _hidden_owner_ids(viewer):
    return blocked_ids(viewer) | set(Block.objects.filter(blocked=viewer).values_list("blocker_id", flat=True))


def _private_owner_ids():
    return Profile.objects.filter(share_runs=False).values("user_id")


def feed_runs(viewer):
    followees = Follow.objects.filter(follower=viewer).values("followee_id")
    return (
        RouteRun.objects.filter(user_id__in=followees)
        .exclude(user_id__in=_hidden_owner_ids(viewer))
        .exclude(user_id__in=_private_owner_ids())
        .exclude(user_id=viewer.id)
    )


def _path(route_lines):
    points = []
    for line in route_lines or []:
        if isinstance(line, dict):
            points.extend(line.get("coordinates") or [])
    points = [point for point in points if isinstance(point, (list, tuple)) and len(point) >= 2]
    if len(points) <= MAX_PATH_POINTS:
        return [[point[0], point[1]] for point in points]
    step = (len(points) - 1) / (MAX_PATH_POINTS - 1)
    return [[points[round(index * step)][0], points[round(index * step)][1]] for index in range(MAX_PATH_POINTS)]


def _feed_item(run, language):
    route = run.route
    start_name, end_name = route.localized_names(language)
    shared_route = getattr(route, "shared", None)
    owner = run.user
    return {
        "id": run.id,
        "user": {
            "username": owner.username,
            "display_name": get_profile(owner).display_name,
            "avatar_url": avatar_url(owner),
        },
        "finished_at": run.finished_at,
        "distance_m": run.distance_m,
        "duration_s": run.duration_s,
        "average_pace_s_per_km": round(run.duration_s * 1000 / run.distance_m) if run.distance_m else None,
        "start_name": start_name,
        "end_name": end_name,
        "shared_title": shared_route.title if shared_route else "",
        "path": _path(route.route),
        "kudos_count": run.kudos_count,
        "has_kudos": run.has_kudos,
    }


def _page_size(value):
    try:
        size = int(value)
    except (TypeError, ValueError):
        return DEFAULT_PAGE_SIZE
    return min(max(size, 1), MAX_PAGE_SIZE)


@api_view(["GET"])
def friends_feed(request):
    viewer = request.user
    if not viewer.is_authenticated:
        return _auth_required()
    size = _page_size(request.query_params.get("limit"))
    runs = (
        feed_runs(viewer)
        .select_related("user", "route", "route__shared")
        .annotate(
            kudos_count=Count("kudos", distinct=True),
            has_kudos=Exists(RunKudos.objects.filter(run=OuterRef("pk"), user=viewer)),
        )
        .order_by("-finished_at", "-id")
    )
    before = request.query_params.get("before")
    if before is not None:
        try:
            cursor = RouteRun.objects.filter(id=int(before)).values("finished_at", "id").first()
        except (TypeError, ValueError):
            return _error("before must be a run id.", status.HTTP_400_BAD_REQUEST)
        if cursor is None:
            return _error("before must be a run id.", status.HTTP_400_BAD_REQUEST)
        runs = runs.filter(
            Q(finished_at__lt=cursor["finished_at"]) | Q(finished_at=cursor["finished_at"], id__lt=cursor["id"])
        )
    page = list(runs[: size + 1])
    has_more = len(page) > size
    page = page[:size]
    language = request_language(request)
    data = {
        "items": [_feed_item(run, language) for run in page],
        "next_before": page[-1].id if has_more else None,
    }
    return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)


def _kudos_refusal(run, viewer):
    owner = run.user
    if owner.id == viewer.id:
        return _error("You can't give kudos to your own run.", status.HTTP_400_BAD_REQUEST)
    if blocked_between(viewer, owner) or not shares_runs(owner):
        return _error("You can't give kudos to this run.", status.HTTP_403_FORBIDDEN)
    if not Follow.objects.filter(follower=viewer, followee=owner).exists():
        return _error("Follow this runner to give kudos.", status.HTTP_403_FORBIDDEN)
    return None


def _can_view_kudos(run, viewer):
    owner = run.user
    if owner.id == viewer.id:
        return True
    if blocked_between(viewer, owner) or not shares_runs(owner):
        return False
    return Follow.objects.filter(follower=viewer, followee=owner).exists()


def _kudos_state(run, viewer):
    return {
        "id": run.id,
        "kudos_count": run.kudos.count(),
        "has_kudos": run.kudos.filter(user=viewer).exists(),
    }


def _kudos_format(meters):
    return f"{meters / 1000:.2f}".rstrip("0").rstrip(".") + "km"


@api_view(["GET", "POST", "DELETE"])
def run_kudos(request, run_id):
    viewer = request.user
    if not viewer.is_authenticated:
        return _auth_required()
    run = RouteRun.objects.select_related("user").filter(id=run_id).first()
    if run is None:
        return _run_not_found()

    if request.method == "GET":
        if not _can_view_kudos(run, viewer):
            return _run_not_found()
        hidden = _hidden_owner_ids(viewer)
        kudos = run.kudos.select_related("user").exclude(user_id__in=hidden)
        following = followed_ids(viewer)
        data = [_user_summary(item.user, viewer, following) for item in kudos]
        return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)

    if request.method == "POST":
        refusal = _kudos_refusal(run, viewer)
        if refusal:
            return refusal
        try:
            with transaction.atomic():
                _, created = RunKudos.objects.get_or_create(run=run, user=viewer)
        except IntegrityError:
            created = False
        if created:
            notify(run.user, "run_kudos", actor=viewer, text=_kudos_format(run.distance_m))
    else:
        RunKudos.objects.filter(run=run, user=viewer).delete()
    return Response({"status": "success", "data": _kudos_state(run, viewer)}, status=status.HTTP_200_OK)


@api_view(["GET", "PUT"])
def privacy_settings(request):
    if not request.user.is_authenticated:
        return _auth_required()
    profile = get_profile(request.user)
    if request.method == "PUT":
        share_runs = request.data.get("share_runs")
        if not isinstance(share_runs, bool):
            return _error("share_runs must be true or false.", status.HTTP_400_BAD_REQUEST)
        profile.share_runs = share_runs
        profile.save(update_fields=["share_runs"])
    return Response({"status": "success", "data": {"share_runs": profile.share_runs}}, status=status.HTTP_200_OK)
