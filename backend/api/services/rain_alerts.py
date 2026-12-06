import logging
import os
import threading
import time
from datetime import datetime, timedelta
from datetime import time as clock
from zoneinfo import ZoneInfo

from django.db import close_old_connections, connection
from django.db.models import F, Q
from django.utils import timezone

from api.models import RunningGroup
from api.services.notifications import notify
from api.services.weather import RAINY_PROBABILITY, condition_for, fetch_hourly


logger = logging.getLogger(__name__)

KST = ZoneInfo("Asia/Seoul")
EVENING_HOUR = 20
MIN_LEAD = timedelta(hours=2)
SHORT_NOTICE = timedelta(days=1)
INTERVAL_SECONDS = 720
ENV_FLAG = "GROUP_REMINDERS"
KIND = "group_weather"
WET_CONDITIONS = ("rain", "thunder", "snow")

TITLES = {
    "ko": {"rain": "비 예보가 있어요 ☔", "snow": "눈 예보가 있어요 ❄️"},
    "en": {"rain": "Rain in the forecast ☔", "snow": "Snow in the forecast ❄️"},
}
BODIES = {
    "ko": {
        "rain": "'{group}' 시간에 비 소식이 있어요{chance}. 우산이나 모자를 챙기거나 모임장과 일정을 확인해 보세요.",
        "snow": "'{group}' 시간에 눈 소식이 있어요{chance}. 미끄러운 길을 조심하고 모임장과 일정을 확인해 보세요.",
    },
    "en": {
        "rain": "Rain is expected during '{group}'{chance}. Bring an umbrella or a cap, or check the plan with the host.",
        "snow": "Snow is expected during '{group}'{chance}. Watch for slippery paths, or check the plan with the host.",
    },
}
CHANCE = {"ko": " (강수확률 {probability}%)", "en": " ({probability}% chance)"}

_started = False
_start_lock = threading.Lock()


def encode_outlook(outlook):
    probability = outlook["probability"]
    return f"{outlook['type']}:{'' if probability is None else probability}"


def alert_message(text, group, language):
    language = language if language in TITLES else "ko"
    kind, _, probability = (text or "").partition(":")
    kind = kind if kind in TITLES[language] else "rain"
    chance = CHANCE[language].format(probability=probability) if probability.isdigit() else ""
    return TITLES[language][kind], BODIES[language][kind].format(group=group, chance=chance)


def rain_outlook(hours):
    probabilities = [hour["precipitation_probability"] for hour in hours if hour["precipitation_probability"] is not None]
    probability = round(max(probabilities)) if probabilities else None
    wet = {condition_for(hour["weather_code"]) for hour in hours if hour["weather_code"] is not None} & set(WET_CONDITIONS)
    if not wet and (probability is None or probability < RAINY_PROBABILITY):
        return None
    return {"type": "snow" if wet == {"snow"} else "rain", "probability": probability}


def forecast_for(group, opener=None):
    start = group.meet_at.astimezone(KST).replace(minute=0, second=0, microsecond=0)
    kwargs = {"opener": opener} if opener is not None else {}
    hours = fetch_hourly(group.start_latitude, group.start_longitude, start, start + timedelta(hours=1), **kwargs)
    return rain_outlook(hours)


def _kst_midnight(day):
    return datetime.combine(day, clock.min, tzinfo=KST)


def due_groups(now):
    local = now.astimezone(KST)
    windows = Q(created_at__gt=F("meet_at") - SHORT_NOTICE)
    if local.hour >= EVENING_HOUR:
        tomorrow = local.date() + timedelta(days=1)
        windows |= Q(meet_at__gte=_kst_midnight(tomorrow), meet_at__lt=_kst_midnight(tomorrow + timedelta(days=1)))
    return RunningGroup.objects.filter(windows, meet_at__gte=now + MIN_LEAD, rain_alert_sent_at__isnull=True)


def send_rain_alerts(now=None, sender=None, opener=None):
    now = now or timezone.now()
    alerted = 0
    for group in list(due_groups(now)):
        try:
            outlook = forecast_for(group, opener=opener)
        except Exception:
            logger.exception("Checking the forecast for group %s failed", group.id)
            continue
        if outlook is None:
            continue
        claimed = RunningGroup.objects.filter(id=group.id, rain_alert_sent_at__isnull=True).update(rain_alert_sent_at=now)
        if claimed != 1:
            continue
        text = encode_outlook(outlook)
        for member in group.members.select_related("user"):
            notify(member.user, KIND, group=group, text=text, sender=sender)
        alerted += 1
    return alerted


def _run_forever(interval):
    while True:
        close_old_connections()
        try:
            send_rain_alerts()
        except Exception:
            logger.exception("Sending rain alerts failed")
        finally:
            connection.close()
        time.sleep(interval)


def start_rain_alert_thread(interval=INTERVAL_SECONDS):
    global _started
    if os.getenv(ENV_FLAG, "").strip() == "0":
        return False
    with _start_lock:
        if _started:
            return False
        _started = True
    threading.Thread(target=_run_forever, args=(interval,), name="rain-alerts", daemon=True).start()
    return True
