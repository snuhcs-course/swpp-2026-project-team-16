from datetime import datetime, timezone as dt_timezone
from unittest import mock
from zoneinfo import ZoneInfo

from django.contrib.auth import get_user_model
from django.test import SimpleTestCase
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Block, Profile, Route, RouteRun
from api.services.challenges import representative_badges


LINE = [{"type": "LineString", "coordinates": [[127.0, 37.5], [127.01, 37.51]]}]
SEOUL = ZoneInfo("Asia/Seoul")
NOW = datetime(2026, 11, 11, 3, 0, tzinfo=dt_timezone.utc)


def badge(badge_id, earned_at):
    return {
        "id": badge_id,
        "title": badge_id,
        "description": "",
        "earned": earned_at is not None,
        "earned_at": earned_at,
        "progress": 1,
        "target": 1,
    }


class RepresentativeBadgeTests(SimpleTestCase):
    def test_picks_the_three_most_recent_and_breaks_ties_by_harder_badge(self):
        badges = [
            badge("first_run", "2026-10-01"),
            badge("runs_10", None),
            badge("single_5k", "2026-11-03"),
            badge("early_bird", "2026-11-03"),
            badge("total_10k", "2026-11-10"),
        ]

        picked = representative_badges(badges)

        self.assertEqual([b["id"] for b in picked], ["total_10k", "early_bird", "single_5k"])
        self.assertEqual(set(picked[0]), {"id", "title", "description", "earned_at"})

    def test_no_earned_badges(self):
        self.assertEqual(representative_badges([badge("first_run", None)]), [])


@mock.patch("api.views.challenges.timezone.now", return_value=NOW)
@mock.patch("api.views.social.timezone.now", return_value=NOW)
class ProfileSummaryTests(APITestCase):
    def setUp(self):
        User = get_user_model()
        self.runner = User.objects.create_user(username="runner", email="runner@test.com", password="password123")
        self.viewer = User.objects.create_user(username="viewer", email="viewer@test.com", password="password123")
        self.run_at(datetime(2026, 10, 30, 8, 0), 4000)
        self.run_at(datetime(2026, 11, 3, 6, 0), 5000)
        self.run_at(datetime(2026, 11, 10, 8, 0), 3000)
        self.run_at(datetime(2026, 11, 11, 8, 0), 2000)

    def run_at(self, local, meters):
        route = Route.objects.create(created_by=self.runner, distance=meters, briefing="b", route=LINE)
        run = RouteRun.objects.create(user=self.runner, route=route, distance_m=meters, duration_s=meters // 3)
        RouteRun.objects.filter(id=run.id).update(finished_at=local.replace(tzinfo=SEOUL))

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def summary(self, username="runner", language="en"):
        response = self.client.get(f"/api/v1/users/{username}/profile/", {"tz": "Asia/Seoul", "language": language})
        self.assertEqual(response.status_code, 200)
        return response.data["data"]["activity_summary"]

    def hide(self):
        Profile.objects.update_or_create(user=self.runner, defaults={"show_activity_summary": False})

    def test_other_users_see_month_total_streak_and_recent_badges(self, *_):
        self.log_in(self.viewer)

        summary = self.summary()

        self.assertTrue(summary["public"])
        self.assertEqual(summary["month_distance_m"], 10000)
        self.assertEqual(summary["month_runs"], 3)
        self.assertEqual(summary["total_distance_m"], 14000)
        self.assertEqual(summary["current_streak"], 2)
        self.assertEqual([b["id"] for b in summary["badges"]], ["total_10k", "early_bird", "single_5k"])
        self.assertEqual(summary["badges"][0]["earned_at"], "2026-11-10")

    def test_badge_titles_follow_the_request_language(self, *_):
        self.assertEqual(self.summary(language="ko")["badges"][0]["title"], "누적 10km")

    def test_logged_out_visitors_see_a_public_summary(self, *_):
        self.assertEqual(self.summary()["month_runs"], 3)

    def test_user_without_runs_gets_an_empty_summary(self, *_):
        summary = self.summary("viewer")

        self.assertEqual(summary["month_distance_m"], 0)
        self.assertEqual(summary["total_distance_m"], 0)
        self.assertEqual(summary["current_streak"], 0)
        self.assertEqual(summary["badges"], [])

    def test_hidden_summary_is_null_for_others(self, *_):
        self.hide()
        self.log_in(self.viewer)
        self.assertIsNone(self.summary())
        self.client.credentials()
        self.assertIsNone(self.summary())

    def test_owner_still_sees_a_hidden_summary(self, *_):
        self.hide()
        self.log_in(self.runner)

        summary = self.summary()

        self.assertFalse(summary["public"])
        self.assertEqual(summary["total_distance_m"], 14000)

    def test_blocked_profile_hides_the_summary(self, *_):
        Block.objects.create(blocker=self.viewer, blocked=self.runner)
        self.log_in(self.viewer)
        self.assertIsNone(self.summary())

    def test_summary_is_hidden_from_users_the_owner_blocked(self, *_):
        Block.objects.create(blocker=self.runner, blocked=self.viewer)
        self.log_in(self.viewer)
        self.assertIsNone(self.summary())

    def test_toggle_through_my_profile(self, *_):
        self.log_in(self.runner)
        self.assertTrue(self.client.get("/api/v1/users/my_profile/").data["data"]["show_activity_summary"])

        response = self.client.patch("/api/v1/users/my_profile/", {"show_activity_summary": False}, format="json")

        self.assertEqual(response.status_code, 200)
        self.assertFalse(response.data["data"]["show_activity_summary"])
        self.assertFalse(Profile.objects.get(user=self.runner).show_activity_summary)
        self.log_in(self.viewer)
        self.assertIsNone(self.summary())

    def test_toggle_rejects_non_boolean_values(self, *_):
        self.log_in(self.runner)
        response = self.client.patch("/api/v1/users/my_profile/", {"show_activity_summary": "no"}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertTrue(Profile.objects.get(user=self.runner).show_activity_summary)

    def test_my_activity_summary(self, *_):
        self.assertEqual(self.client.get("/api/v1/users/my_profile/activity_summary/").status_code, 401)
        self.hide()
        self.log_in(self.runner)

        response = self.client.get("/api/v1/users/my_profile/activity_summary/", {"tz": "Asia/Seoul"})

        self.assertEqual(response.status_code, 200)
        data = response.data["data"]
        self.assertFalse(data["public"])
        self.assertEqual((data["month_distance_m"], data["month_runs"]), (10000, 3))
        self.assertEqual(len(data["badges"]), 3)
