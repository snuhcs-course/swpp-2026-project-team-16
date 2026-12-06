from datetime import date, datetime, timedelta
from io import StringIO
from unittest import mock
from zoneinfo import ZoneInfo

from django.contrib.auth import get_user_model
from django.core.management import call_command
from django.db import IntegrityError
from django.test import TestCase
from django.utils import timezone
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Notification, Route, RouteRun, WeeklyReport
from api.services import weekly_reports
from api.services.notifications import push_payload, render
from api.services.weekly_reports import (
    is_send_time,
    report_body,
    report_week_start,
    send_weekly_reports,
    start_weekly_report_thread,
)
from api.views.profile import get_profile


LINE = [{"type": "LineString", "coordinates": [[127.0, 37.0], [127.01, 37.01]]}]
KST = ZoneInfo("Asia/Seoul")
UTC = ZoneInfo("UTC")
MONDAY_MORNING = datetime(2026, 11, 30, 9, 5, tzinfo=KST)
LAST_WEEK = date(2026, 11, 23)


def kst(*args):
    return datetime(*args, tzinfo=KST)


class WeekBoundaryTests(TestCase):
    def test_report_week_is_the_previous_monday_to_sunday_in_kst(self):
        self.assertEqual(report_week_start(MONDAY_MORNING), LAST_WEEK)
        self.assertEqual(report_week_start(kst(2026, 11, 30, 0, 0)), LAST_WEEK)
        self.assertEqual(report_week_start(datetime(2026, 11, 29, 15, 0, tzinfo=UTC)), LAST_WEEK)
        self.assertEqual(report_week_start(datetime(2026, 11, 29, 14, 59, tzinfo=UTC)), date(2026, 11, 16))
        self.assertEqual(report_week_start(kst(2026, 12, 6, 23, 59)), LAST_WEEK)

    def test_sends_only_on_monday_from_nine_kst(self):
        self.assertFalse(is_send_time(kst(2026, 11, 30, 8, 59)))
        self.assertTrue(is_send_time(kst(2026, 11, 30, 9, 0)))
        self.assertTrue(is_send_time(kst(2026, 11, 30, 23, 59)))
        self.assertFalse(is_send_time(kst(2026, 12, 1, 9, 0)))
        self.assertFalse(is_send_time(kst(2026, 11, 29, 12, 0)))
        self.assertTrue(is_send_time(datetime(2026, 11, 30, 0, 0, tzinfo=UTC)))
        self.assertFalse(is_send_time(datetime(2026, 11, 29, 23, 59, tzinfo=UTC)))


class ReportBodyTests(TestCase):
    def body(self, language, runs, distance_m, previous_runs=0, previous_distance_m=0):
        report = WeeklyReport(
            runs=runs, distance_m=distance_m, previous_runs=previous_runs, previous_distance_m=previous_distance_m
        )
        return report_body(report, language)

    def test_ran_more_than_the_week_before(self):
        self.assertEqual(self.body("ko", 3, 12400, 2, 10300), "지난주 3번, 12.4km 달렸어요. 지지난주보다 2.1km 더 달렸어요 💪")
        self.assertEqual(
            self.body("en", 3, 12400, 2, 10300),
            "You ran 3 times last week, 12.4 km in total. That's 2.1 km more than the week before 💪",
        )

    def test_ran_less_than_the_week_before(self):
        self.assertEqual(self.body("ko", 1, 5000, 3, 9960), "지난주 1번, 5.0km 달렸어요. 지지난주보다 5.0km 덜 달렸어요.")
        self.assertEqual(
            self.body("en", 1, 5000, 3, 9960),
            "You ran once last week, 5.0 km in total. That's 5.0 km less than the week before.",
        )

    def test_same_distance_after_rounding(self):
        self.assertEqual(self.body("ko", 2, 8020, 2, 7980), "지난주 2번, 8.0km 달렸어요. 지지난주와 같은 거리예요.")
        self.assertEqual(
            self.body("en", 2, 8020, 2, 7980),
            "You ran twice last week, 8.0 km in total. That's the same distance as the week before.",
        )

    def test_first_week_after_a_break_is_cheered(self):
        self.assertEqual(self.body("ko", 2, 6050), "지난주 2번, 6.1km 달렸어요. 좋은 출발이에요. 이번 주도 힘차게 달려 봐요! 🏃")
        self.assertEqual(
            self.body("en", 2, 6050),
            "You ran twice last week, 6.1 km in total. Great start, let's keep it going this week! 🏃",
        )

    def test_rested_week_gets_a_gentle_nudge(self):
        self.assertEqual(self.body("ko", 0, 0, 2, 7000), "지난주에는 쉬었네요. 이번 주에 가볍게 한 번 달려 볼까요?")
        self.assertEqual(self.body("en", 0, 0, 2, 7000), "You took a break last week. How about an easy run this week?")

    def test_unknown_language_falls_back_to_korean(self):
        self.assertEqual(self.body("fr", 0, 0), "지난주에는 쉬었네요. 이번 주에 가볍게 한 번 달려 볼까요?")


class SendWeeklyReportTests(TestCase):
    def setUp(self):
        User = get_user_model()
        self.alice = User.objects.create_user(username="alice", email="a@test.com", password="password123")
        self.bob = User.objects.create_user(username="bob", email="b@test.com", password="password123")
        self.route = Route.objects.create(created_by=self.alice, distance=3000, briefing="b", route=LINE)
        self.sent = []

    def run_at(self, user, finished_at, distance_m):
        run = RouteRun.objects.create(user=user, route=self.route, distance_m=distance_m, duration_s=1200)
        RouteRun.objects.filter(id=run.id).update(finished_at=finished_at)
        return run

    def send(self, now=MONDAY_MORNING, force=False):
        return send_weekly_reports(now=now, force=force, sender=self.sent.append)

    def test_counts_runs_by_kst_week_boundaries(self):
        self.run_at(self.alice, kst(2026, 11, 23, 0, 0), 3000)
        self.run_at(self.alice, kst(2026, 11, 29, 23, 59), 4000)
        self.run_at(self.alice, kst(2026, 11, 30, 0, 0), 9000)
        self.run_at(self.alice, kst(2026, 11, 22, 23, 59), 5000)
        self.run_at(self.alice, kst(2026, 11, 16, 0, 0), 1000)
        self.run_at(self.alice, kst(2026, 11, 15, 23, 59), 7000)

        self.assertEqual(self.send(), 1)

        report = WeeklyReport.objects.get(user=self.alice)
        self.assertEqual(report.week_start, LAST_WEEK)
        self.assertEqual((report.runs, report.distance_m), (2, 7000))
        self.assertEqual((report.previous_runs, report.previous_distance_m), (2, 6000))
        notification = Notification.objects.get(recipient=self.alice, kind="weekly_report")
        self.assertEqual(notification.weekly_report, report)
        self.assertEqual(
            render(notification, "ko"),
            ("지난주 러닝 리포트", "지난주 2번, 7.0km 달렸어요. 지지난주보다 1.0km 더 달렸어요 💪"),
        )
        self.assertEqual(render(notification, "en")[0], "Your weekly running report")
        payload = push_payload(notification, "en")
        self.assertEqual(payload["kind"], "weekly_report")
        self.assertTrue(payload["body"].startswith("You ran twice last week"))
        self.assertEqual(self.sent, [notification])

    def test_nudges_users_who_rested_last_week_but_ran_recently(self):
        self.run_at(self.bob, kst(2026, 11, 3, 7, 0), 5000)

        self.assertEqual(self.send(), 1)

        notification = Notification.objects.get(recipient=self.bob)
        self.assertEqual(render(notification, "en")[1], "You took a break last week. How about an easy run this week?")

    def test_skips_users_without_runs_in_the_last_four_weeks(self):
        self.run_at(self.alice, kst(2026, 11, 1, 23, 59), 5000)
        self.run_at(self.bob, kst(2026, 11, 30, 7, 0), 5000)

        self.assertEqual(self.send(), 0)
        self.assertFalse(WeeklyReport.objects.exists())
        self.assertFalse(Notification.objects.exists())

    def test_sends_once_per_week_per_user(self):
        self.run_at(self.alice, kst(2026, 11, 25, 7, 0), 5000)
        self.run_at(self.bob, kst(2026, 11, 26, 7, 0), 3000)

        self.assertEqual(self.send(), 2)
        self.assertEqual(self.send(MONDAY_MORNING + timedelta(minutes=5)), 0)
        self.assertEqual(self.send(kst(2026, 11, 30, 22, 0), force=True), 0)

        self.assertEqual(Notification.objects.filter(kind="weekly_report").count(), 2)
        self.assertEqual(len(self.sent), 2)

    def test_next_monday_sends_a_new_report(self):
        self.run_at(self.alice, kst(2026, 11, 25, 7, 0), 5000)
        self.send()

        self.assertEqual(self.send(kst(2026, 12, 7, 9, 0)), 1)

        self.assertEqual(
            list(WeeklyReport.objects.filter(user=self.alice).values_list("week_start", flat=True)),
            [date(2026, 11, 30), LAST_WEEK],
        )

    def test_losing_the_claim_race_sends_nothing(self):
        self.run_at(self.alice, kst(2026, 11, 25, 7, 0), 5000)

        with mock.patch.object(WeeklyReport.objects, "create", side_effect=IntegrityError):
            self.assertEqual(self.send(), 0)

        self.assertFalse(Notification.objects.exists())
        self.assertEqual(self.sent, [])

    def test_skips_users_who_turned_the_report_off(self):
        self.run_at(self.alice, kst(2026, 11, 25, 7, 0), 5000)
        self.run_at(self.bob, kst(2026, 11, 25, 7, 0), 5000)
        profile = get_profile(self.alice)
        profile.notification_settings = {"weekly_report": False}
        profile.save()

        self.assertEqual(self.send(), 1)

        self.assertEqual([n.recipient for n in Notification.objects.all()], [self.bob])
        self.assertFalse(WeeklyReport.objects.filter(user=self.alice).exists())

    def test_skips_inactive_users(self):
        self.run_at(self.alice, kst(2026, 11, 25, 7, 0), 5000)
        self.alice.is_active = False
        self.alice.save()

        self.assertEqual(self.send(), 0)

    def test_waits_until_monday_nine_unless_forced(self):
        self.run_at(self.alice, kst(2026, 11, 25, 7, 0), 5000)

        self.assertEqual(self.send(kst(2026, 11, 30, 8, 59)), 0)
        self.assertEqual(self.send(kst(2026, 12, 1, 10, 0)), 0)
        self.assertFalse(WeeklyReport.objects.exists())
        self.assertEqual(self.send(kst(2026, 12, 1, 10, 0), force=True), 1)
        self.assertEqual(WeeklyReport.objects.get().week_start, LAST_WEEK)

    @mock.patch("api.services.notifications.send_push_async")
    def test_management_command(self, _):
        week_start = report_week_start(timezone.now())
        self.run_at(self.alice, datetime.combine(week_start, datetime.min.time(), tzinfo=KST) + timedelta(days=2), 5000)
        out = StringIO()

        with mock.patch.object(weekly_reports, "is_send_time", return_value=False):
            call_command("send_weekly_reports", stdout=out)
            self.assertIn("Sent 0 weekly report(s).", out.getvalue())
            call_command("send_weekly_reports", "--now", stdout=out)

        self.assertIn("Sent 1 weekly report(s).", out.getvalue())
        self.assertEqual(WeeklyReport.objects.get().week_start, week_start)
        self.assertEqual(Notification.objects.filter(kind="weekly_report").count(), 1)

    @mock.patch("api.services.weekly_reports.threading.Thread")
    def test_thread_starts_by_default_once_and_can_be_turned_off(self, thread):
        with mock.patch.dict("os.environ", {"WEEKLY_REPORTS": "0"}), mock.patch.object(weekly_reports, "_started", False):
            self.assertFalse(start_weekly_report_thread())
        with mock.patch.dict("os.environ", {"WEEKLY_REPORTS": ""}), mock.patch.object(weekly_reports, "_started", False):
            self.assertTrue(start_weekly_report_thread())
            self.assertFalse(start_weekly_report_thread())
        thread.assert_called_once()
        self.assertTrue(thread.call_args.kwargs["daemon"])


class WeeklyReportApiTests(APITestCase):
    def setUp(self):
        self.user = get_user_model().objects.create_user(username="alice", email="a@test.com", password="password123")
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.create(user=self.user).key}")

    def test_lists_the_report_in_the_requested_language(self):
        report = WeeklyReport.objects.create(
            user=self.user, week_start=LAST_WEEK, runs=3, distance_m=12400, previous_runs=1, previous_distance_m=12400
        )
        Notification.objects.create(recipient=self.user, kind="weekly_report", weekly_report=report)

        english = self.client.get("/api/v1/notifications/?language=en").data["data"]["items"][0]
        korean = self.client.get("/api/v1/notifications/?language=ko").data["data"]["items"][0]

        self.assertEqual(english["kind"], "weekly_report")
        self.assertEqual(english["title"], "Your weekly running report")
        self.assertEqual(
            english["body"], "You ran 3 times last week, 12.4 km in total. That's the same distance as the week before."
        )
        self.assertEqual(korean["body"], "지난주 3번, 12.4km 달렸어요. 지지난주와 같은 거리예요.")

    def test_the_report_can_be_turned_off(self):
        url = "/api/v1/users/my_profile/notification_settings/"
        self.assertTrue(self.client.get(url).data["data"]["weekly_report"])

        updated = self.client.put(url, {"weekly_report": False}, format="json").data["data"]

        self.assertFalse(updated["weekly_report"])
