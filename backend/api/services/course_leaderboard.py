import math

from django.db.models import F, Min, Window
from django.db.models.functions import RowNumber

from api.models import RouteRun
from api.services.blocks import blocked_either_way_ids


COMPLETION_RATIO = 0.9
LEADERBOARD_SIZE = 10
BEST_RUN_ORDER = ("duration_s", "finished_at", "id")


def completion_distance(route):
    return max(1, math.ceil(route.distance * COMPLETION_RATIO))


def is_completion(run, route):
    return run.duration_s > 0 and run.distance_m >= completion_distance(route)


def completed_runs(route):
    return RouteRun.objects.filter(route_id=route.id, distance_m__gte=completion_distance(route), duration_s__gt=0)


def visible_completed_runs(route, viewer):
    runs = completed_runs(route)
    hidden = blocked_either_way_ids(viewer)
    if hidden:
        runs = runs.exclude(user_id__in=hidden)
    return runs


def best_run_per_user(runs):
    return runs.annotate(
        position=Window(
            RowNumber(),
            partition_by=[F("user_id")],
            order_by=[F(field).asc() for field in BEST_RUN_ORDER],
        )
    ).filter(position=1)


def rank_for(runs, duration_s):
    return runs.values("user_id").annotate(best=Min("duration_s")).filter(best__lt=duration_s).count() + 1


def _entry_data(run, rank, viewer):
    profile = getattr(run.user, "profile", None)
    avatar_url = None
    if profile is not None and profile.avatar_updated_at:
        avatar_url = f"api/v1/users/{run.user_id}/avatar/?v={int(profile.avatar_updated_at.timestamp())}"
    return {
        "rank": rank,
        "run_id": run.id,
        "username": run.user.username,
        "display_name": profile.display_name if profile is not None else "",
        "avatar_url": avatar_url,
        "duration_s": run.duration_s,
        "distance_m": run.distance_m,
        "pace_s_per_km": round(run.duration_s * 1000 / run.distance_m),
        "finished_at": run.finished_at,
        "is_me": viewer.is_authenticated and run.user_id == viewer.id,
    }


def leaderboard(route, viewer):
    runs = visible_completed_runs(route, viewer)
    top = best_run_per_user(runs).select_related("user", "user__profile").order_by(*BEST_RUN_ORDER)[:LEADERBOARD_SIZE]
    entries = []
    for index, run in enumerate(top):
        tied = bool(entries) and entries[-1]["duration_s"] == run.duration_s
        entries.append(_entry_data(run, entries[-1]["rank"] if tied else index + 1, viewer))

    me = None
    if viewer.is_authenticated:
        me = next((entry for entry in entries if entry["is_me"]), None)
        if me is None:
            best = runs.filter(user_id=viewer.id).select_related("user", "user__profile").order_by(*BEST_RUN_ORDER).first()
            if best is not None:
                me = _entry_data(best, rank_for(runs, best.duration_s), viewer)

    return {
        "route_distance": route.distance,
        "completion_distance_m": completion_distance(route),
        "runner_count": runs.values("user_id").distinct().count(),
        "entries": entries,
        "me": me,
    }


def course_record(run, route):
    if not is_completion(run, route):
        return None
    previous_best = (
        completed_runs(route).filter(user_id=run.user_id, id__lt=run.id).aggregate(best=Min("duration_s"))["best"]
    )
    is_personal_best = previous_best is None or run.duration_s < previous_best
    best = run.duration_s if is_personal_best else previous_best
    return {
        "duration_s": run.duration_s,
        "best_duration_s": best,
        "previous_best_s": previous_best,
        "is_first": previous_best is None,
        "is_personal_best": is_personal_best,
        "improvement_s": previous_best - run.duration_s if previous_best is not None and is_personal_best else None,
        "rank": rank_for(visible_completed_runs(route, run.user), best),
    }
