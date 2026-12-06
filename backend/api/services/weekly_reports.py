import logging
import os
import threading
import time
from datetime import datetime, timedelta
from datetime import time as clock
from zoneinfo import ZoneInfo

from django.contrib.auth import get_user_model
from django.db import IntegrityError, close_old_connections, connection, transaction
from django.db.models import Count, Q, Sum
from django.utils import timezone

from api.models import RouteRun, WeeklyReport
from api.services.notifications import notify, user_settings


logger = logging.getLogger(__name__)

KST = ZoneInfo("Asia/Seoul")
SEND_HOUR = 9
LOOKBACK_WEEKS = 4
INTERVAL_SECONDS = 300
ENV_FLAG = "WEEKLY_REPORTS"
KIND = "weekly_report"

SUMMARY = {
    "ko": "지난주 {count}, {km}km 달렸어요.",
    "en": "You ran {count} last week, {km} km in total.",
}
COMPARISON = {
    "ko": {
        "more": "지지난주보다 {diff}km 더 달렸어요 💪",
        "less": "지지난주보다 {diff}km 덜 달렸어요.",
        "same": "지지난주와 같은 거리예요.",
        "fresh": "좋은 출발이에요. 이번 주도 힘차게 달려 봐요! 🏃",
    },
    "en": {
        "more": "That's {diff} km more than the week before 💪",
        "less": "That's {diff} km less than the week before.",
        "same": "That's the same distance as the week before.",
        "fresh": "Great start, let's keep it going this week! 🏃",
    },
}
RESTED = {
    "ko": "지난주에는 쉬었네요. 이번 주에 가볍게 한 번 달려 볼까요?",
    "en": "You took a break last week. How about an easy run this week?",
}

_started = False
_start_lock = threading.Lock()


def _tenths(meters):
    return (meters + 50) // 100


def _km(tenths):
    return f"{tenths // 10}.{tenths % 10}"


def _count(runs, language):
    if language == "ko":
        return f"{runs}번"
    if runs == 1:
        return "once"
    if runs == 2:
        return "twice"
    return f"{runs} times"


def report_body(report, language):
    language = language if language in SUMMARY else "ko"
    if report.runs == 0:
        return RESTED[language]
    current = _tenths(report.distance_m)
    summary = SUMMARY[language].format(count=_count(report.runs, language), km=_km(current))
    if report.previous_runs == 0:
        return f"{summary} {COMPARISON[language]['fresh']}"
    diff = current - _tenths(report.previous_distance_m)
    key = "more" if diff > 0 else "less" if diff < 0 else "same"
    return f"{summary} {COMPARISON[language][key].format(diff=_km(abs(diff)))}"


def report_week_start(now):
    local = now.astimezone(KST)
    return local.date() - timedelta(days=local.weekday() + 7)


def is_send_time(now):
    local = now.astimezone(KST)
    return local.weekday() == 0 and local.hour >= SEND_HOUR


def _kst_midnight(day):
    return datetime.combine(day, clock.min, tzinfo=KST)


def weekly_totals(week_start):
    week_begin = _kst_midnight(week_start)
    week_end = _kst_midnight(week_start + timedelta(days=7))
    previous_begin = _kst_midnight(week_start - timedelta(days=7))
    window_begin = _kst_midnight(week_start - timedelta(days=7 * (LOOKBACK_WEEKS - 1)))
    last_week = Q(finished_at__gte=week_begin)
    previous_week = Q(finished_at__gte=previous_begin, finished_at__lt=week_begin)
    return (
        RouteRun.objects.filter(finished_at__gte=window_begin, finished_at__lt=week_end)
        .values("user_id")
        .annotate(
            week_runs=Count("id", filter=last_week),
            week_distance=Sum("distance_m", filter=last_week, default=0),
            previous_week_runs=Count("id", filter=previous_week),
            previous_week_distance=Sum("distance_m", filter=previous_week, default=0),
        )
        .order_by("user_id")
    )


def send_weekly_reports(now=None, force=False, sender=None):
    now = now or timezone.now()
    if not force and not is_send_time(now):
        return 0
    week_start = report_week_start(now)
    already_sent = set(WeeklyReport.objects.filter(week_start=week_start).values_list("user_id", flat=True))
    rows = list(weekly_totals(week_start))
    users = get_user_model().objects.in_bulk([row["user_id"] for row in rows])
    sent = 0
    for totals in rows:
        user = users.get(totals["user_id"])
        if user is None or not user.is_active or user.id in already_sent:
            continue
        if not user_settings(user).get(KIND, True):
            continue
        try:
            with transaction.atomic():
                report = WeeklyReport.objects.create(
                    user=user,
                    week_start=week_start,
                    runs=totals["week_runs"],
                    distance_m=totals["week_distance"],
                    previous_runs=totals["previous_week_runs"],
                    previous_distance_m=totals["previous_week_distance"],
                )
        except IntegrityError:
            continue
        notify(user, KIND, weekly_report=report, sender=sender)
        sent += 1
    return sent


def _run_forever(interval):
    while True:
        close_old_connections()
        try:
            send_weekly_reports()
        except Exception:
            logger.exception("Sending weekly reports failed")
        finally:
            connection.close()
        time.sleep(interval)


def start_weekly_report_thread(interval=INTERVAL_SECONDS):
    global _started
    if os.getenv(ENV_FLAG, "").strip() == "0":
        return False
    with _start_lock:
        if _started:
            return False
        _started = True
    threading.Thread(target=_run_forever, args=(interval,), name="weekly-reports", daemon=True).start()
    return True
