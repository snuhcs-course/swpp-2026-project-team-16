import json
import urllib.error
import urllib.parse
from datetime import datetime, timedelta
from io import StringIO
from unittest import mock
from zoneinfo import ZoneInfo

from django.contrib.auth import get_user_model
from django.core.management import call_command
from django.test import TestCase

from api.models import GroupMember, Notification, Route, RunningGroup
from api.services import rain_alerts
from api.services.notifications import KINDS, push_payload, render
from api.services.rain_alerts import alert_message, rain_outlook, send_rain_alerts, start_rain_alert_thread
from api.services.weather import WeatherError, fetch_hourly
from api.views.profile import get_profile


KST = ZoneInfo("Asia/Seoul")
LINE = [{"type": "LineString", "coordinates": [[127.0, 37.0], [127.01, 37.01]]}]


def kst(day, hour, minute=0):
    return datetime(2026, 12, day, hour, minute, tzinfo=KST)


def hours(*pairs):
    return [{"time": f"T{index}", "precipitation_probability": p, "weather_code": c} for index, (p, c) in enumerate(pairs)]


RAINY = hours((70, 61), (40, 3))
DRY = hours((10, 0), (20, 3))


class FakeResponse:
    def __init__(self, payload):
        self.payload = payload

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False

    def read(self, *args):
        return json.dumps(self.payload).encode()


class RainAlertTests(TestCase):
    def setUp(self):
        User = get_user_model()
        self.host = User.objects.create_user(username="host", email="h@test.com", password="password123")
        self.runner = User.objects.create_user(username="runner", email="r@test.com", password="password123")
        self.route = Route.objects.create(created_by=self.host, distance=3000, briefing="b", route=LINE)
        self.sent = []

    def make_group(self, meet_at, title="Crew", created_at=None):
        group = RunningGroup.objects.create(
            host=self.host, route=self.route, title=title, capacity=4,
            meet_at=meet_at, join_deadline=meet_at - timedelta(minutes=1),
            start_latitude=37.5, start_longitude=127.0,
        )
        RunningGroup.objects.filter(id=group.id).update(created_at=created_at or meet_at - timedelta(days=3))
        for user in (self.host, self.runner):
            GroupMember.objects.create(group=group, user=user)
        return group

    def run_alerts(self, now, forecast=RAINY):
        with mock.patch("api.services.rain_alerts.fetch_hourly", return_value=forecast) as fetch:
            alerted = send_rain_alerts(now=now, sender=self.sent.append)
        return alerted, fetch

    def test_rainy_evening_before_alerts_every_member_once(self):
        group = self.make_group(kst(8, 7, 30))

        alerted, fetch = self.run_alerts(kst(7, 20, 5))
        self.assertEqual(alerted, 1)
        latitude, longitude, start, end = fetch.call_args.args
        self.assertEqual((latitude, longitude), (37.5, 127.0))
        self.assertEqual((start, end), (kst(8, 7), kst(8, 8)))

        again, fetch = self.run_alerts(kst(7, 20, 20))
        self.assertEqual(again, 0)
        fetch.assert_not_called()

        notifications = Notification.objects.filter(kind="group_weather")
        self.assertEqual(sorted(n.recipient.username for n in notifications), ["host", "runner"])
        self.assertEqual(len(self.sent), 2)
        group.refresh_from_db()
        self.assertEqual(group.rain_alert_sent_at, kst(7, 20, 5))
        notification = notifications.first()
        self.assertEqual(
            render(notification, "ko"),
            ("비 예보가 있어요 ☔", "'Crew' 시간에 비 소식이 있어요 (강수확률 70%). 우산이나 모자를 챙기거나 모임장과 일정을 확인해 보세요."),
        )
        self.assertEqual(
            render(notification, "en"),
            ("Rain in the forecast ☔", "Rain is expected during 'Crew' (70% chance). Bring an umbrella or a cap, or check the plan with the host."),
        )
        payload = push_payload(notification, "ko")
        self.assertEqual(payload["kind"], "group_weather")
        self.assertEqual(payload["group_id"], str(group.id))

    def test_dry_forecast_sends_nothing_and_checks_again_later(self):
        group = self.make_group(kst(8, 7))

        self.assertEqual(self.run_alerts(kst(7, 20, 5), DRY)[0], 0)
        group.refresh_from_db()
        self.assertIsNone(group.rain_alert_sent_at)
        self.assertFalse(Notification.objects.exists())

        self.assertEqual(self.run_alerts(kst(7, 20, 20))[0], 1)

    def test_evening_window_waits_until_eight_pm_kst(self):
        self.make_group(kst(8, 7))

        alerted, fetch = self.run_alerts(kst(7, 19, 55))
        self.assertEqual(alerted, 0)
        fetch.assert_not_called()
        self.assertEqual(self.run_alerts(kst(7, 20, 0))[0], 1)

    def test_evening_window_only_covers_the_next_day(self):
        self.make_group(kst(9, 7), title="Day after")
        self.make_group(kst(7, 21), title="Tonight")

        alerted, fetch = self.run_alerts(kst(7, 20, 5))
        self.assertEqual(alerted, 0)
        fetch.assert_not_called()

    def test_short_notice_meetup_is_checked_right_away(self):
        self.make_group(kst(8, 9), created_at=kst(8, 6, 30))

        alerted, fetch = self.run_alerts(kst(8, 6, 40))
        self.assertEqual(alerted, 1)
        fetch.assert_called_once()

    def test_short_notice_stops_two_hours_before_the_meetup(self):
        self.make_group(kst(8, 9), created_at=kst(8, 6, 30))

        alerted, fetch = self.run_alerts(kst(8, 7, 1))
        self.assertEqual(alerted, 0)
        fetch.assert_not_called()

    def test_meetups_planned_a_day_ahead_are_not_short_notice(self):
        self.make_group(kst(9, 9), created_at=kst(8, 8))

        alerted, fetch = self.run_alerts(kst(8, 10))
        self.assertEqual(alerted, 0)
        fetch.assert_not_called()

    def test_past_and_deleted_meetups_are_skipped(self):
        self.make_group(kst(8, 6), created_at=kst(8, 1))
        cancelled = self.make_group(kst(8, 12), created_at=kst(8, 1))
        cancelled.delete()

        alerted, fetch = self.run_alerts(kst(8, 7))
        self.assertEqual(alerted, 0)
        fetch.assert_not_called()

    def test_losing_the_claim_race_sends_nothing(self):
        group = self.make_group(kst(8, 7))
        original_filter = RunningGroup.objects.filter

        def claim_first(*args, **kwargs):
            if "id" in kwargs and "rain_alert_sent_at__isnull" in kwargs:
                original_filter(id=group.id).update(rain_alert_sent_at=kst(7, 20))
            return original_filter(*args, **kwargs)

        with mock.patch.object(RunningGroup.objects, "filter", side_effect=claim_first):
            self.assertEqual(self.run_alerts(kst(7, 20, 5))[0], 0)
        self.assertFalse(Notification.objects.exists())

    def test_disabled_kind_is_neither_stored_nor_pushed(self):
        self.make_group(kst(8, 7))
        profile = get_profile(self.runner)
        profile.notification_settings = {"group_weather": False}
        profile.save()

        self.run_alerts(kst(7, 20, 5))

        self.assertEqual([n.recipient.username for n in Notification.objects.filter(kind="group_weather")], ["host"])
        self.assertEqual([n.recipient.username for n in self.sent], ["host"])

    def test_forecast_failure_is_logged_and_retried_next_time(self):
        failing = self.make_group(kst(8, 7), title="Failing")
        self.make_group(kst(8, 8), title="Working")

        def forecast(latitude, longitude, start, end):
            if start == kst(8, 7):
                raise WeatherError("down")
            return RAINY

        with mock.patch("api.services.rain_alerts.fetch_hourly", side_effect=forecast), self.assertLogs("api.services.rain_alerts", "ERROR"):
            self.assertEqual(send_rain_alerts(now=kst(7, 20, 5), sender=self.sent.append), 1)
        failing.refresh_from_db()
        self.assertIsNone(failing.rain_alert_sent_at)

        self.assertEqual(self.run_alerts(kst(7, 20, 20))[0], 1)
        failing.refresh_from_db()
        self.assertIsNotNone(failing.rain_alert_sent_at)

    def test_snow_message(self):
        self.make_group(kst(8, 7))

        self.run_alerts(kst(7, 20, 5), hours((80, 73), (90, 75)))

        notification = Notification.objects.filter(kind="group_weather").first()
        self.assertEqual(
            render(notification, "ko"),
            ("눈 예보가 있어요 ❄️", "'Crew' 시간에 눈 소식이 있어요 (강수확률 90%). 미끄러운 길을 조심하고 모임장과 일정을 확인해 보세요."),
        )
        self.assertEqual(render(notification, "en")[0], "Snow in the forecast ❄️")

    @mock.patch("api.services.notifications.send_push_async")
    def test_management_command(self, _):
        self.make_group(kst(8, 9), created_at=kst(8, 6, 30))
        out = StringIO()

        with mock.patch("api.services.rain_alerts.timezone.now", return_value=kst(8, 6, 40)), \
                mock.patch("api.services.rain_alerts.fetch_hourly", return_value=RAINY):
            call_command("send_rain_alerts", stdout=out)

        self.assertIn("1 meetup", out.getvalue())
        self.assertEqual(Notification.objects.filter(kind="group_weather").count(), 2)

    @mock.patch("api.services.rain_alerts.threading.Thread")
    def test_thread_starts_by_default_once_and_can_be_turned_off(self, thread):
        with mock.patch.dict("os.environ", {"GROUP_REMINDERS": "0"}), mock.patch.object(rain_alerts, "_started", False):
            self.assertFalse(start_rain_alert_thread())
        with mock.patch.dict("os.environ", {"GROUP_REMINDERS": ""}), mock.patch.object(rain_alerts, "_started", False):
            self.assertTrue(start_rain_alert_thread())
            self.assertFalse(start_rain_alert_thread())
        thread.assert_called_once()
        self.assertTrue(thread.call_args.kwargs["daemon"])
        self.assertEqual(thread.call_args.kwargs["args"], (rain_alerts.INTERVAL_SECONDS,))
        self.assertTrue(600 <= rain_alerts.INTERVAL_SECONDS <= 900)

    def test_loop_survives_errors(self):
        with mock.patch("api.services.rain_alerts.send_rain_alerts", side_effect=RuntimeError("boom")), \
                mock.patch("api.services.rain_alerts.time.sleep", side_effect=[None, StopIteration]), \
                self.assertLogs("api.services.rain_alerts", "ERROR"):
            with self.assertRaises(StopIteration):
                rain_alerts._run_forever(1)


class RainOutlookTests(TestCase):
    def test_rain_rule(self):
        self.assertEqual(rain_outlook(hours((60, 3), (10, 3))), {"type": "rain", "probability": 60})
        self.assertIsNone(rain_outlook(hours((59, 3), (10, 2))))
        self.assertEqual(rain_outlook(hours((30, 80), (20, 3))), {"type": "rain", "probability": 30})
        self.assertEqual(rain_outlook(hours((10, 3), (20, 95))), {"type": "rain", "probability": 20})
        self.assertEqual(rain_outlook(hours((None, 63), (None, 3))), {"type": "rain", "probability": None})
        self.assertEqual(rain_outlook(hours((40, 71), (50, 61))), {"type": "rain", "probability": 50})
        self.assertEqual(rain_outlook(hours((40, 85), (50, 3))), {"type": "snow", "probability": 50})
        self.assertIsNone(rain_outlook(hours((None, None))))

    def test_message_without_probability(self):
        self.assertEqual(alert_message("rain:", "Crew", "ko")[1], "'Crew' 시간에 비 소식이 있어요. 우산이나 모자를 챙기거나 모임장과 일정을 확인해 보세요.")
        self.assertEqual(alert_message("rain:", "Crew", "en")[1], "Rain is expected during 'Crew'. Bring an umbrella or a cap, or check the plan with the host.")

    def test_kind_is_registered(self):
        self.assertEqual(KINDS[-1], "group_weather")


class FetchHourlyTests(TestCase):
    def test_requests_the_meetup_hours_with_a_timeout(self):
        calls = []

        def opener(request, timeout):
            calls.append((request.full_url, timeout))
            return FakeResponse({"hourly": {
                "time": ["2026-12-08T07:00", "2026-12-08T08:00"],
                "precipitation_probability": [70, 40],
                "weather_code": [61, 3],
            }})

        result = fetch_hourly(37.5, 127.0, kst(8, 7), kst(8, 8), opener=opener)

        self.assertEqual(result[0], {"time": "2026-12-08T07:00", "precipitation_probability": 70, "weather_code": 61})
        self.assertEqual(len(calls), 1)
        url, timeout = calls[0]
        self.assertEqual(timeout, 6)
        query = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        self.assertEqual(query["hourly"], ["precipitation_probability,weather_code"])
        self.assertEqual(query["start_hour"], ["2026-12-08T07:00"])
        self.assertEqual(query["end_hour"], ["2026-12-08T08:00"])
        self.assertEqual(query["timezone"], ["Asia/Seoul"])

    def test_errors_become_weather_errors(self):
        def failing(request, timeout):
            raise urllib.error.URLError("down")

        with self.assertRaises(WeatherError):
            fetch_hourly(37.5, 127.0, kst(8, 7), kst(8, 8), opener=failing)
        with self.assertRaises(WeatherError):
            fetch_hourly(37.5, 127.0, kst(8, 7), kst(8, 8), opener=lambda request, timeout: FakeResponse({"hourly": {}}))
