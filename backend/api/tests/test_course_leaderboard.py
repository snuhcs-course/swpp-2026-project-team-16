from datetime import timedelta

from django.contrib.auth import get_user_model
from django.utils import timezone
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Block, Profile, Route, RouteRun, SharedRoute


RUNS_URL = "/api/v1/runs/"
LINE = [{"type": "LineString", "coordinates": [[127.0, 37.0], [127.01, 37.01]]}]


class CourseLeaderboardTestBase(APITestCase):
    def setUp(self):
        self.User = get_user_model()
        self.viewer = self.user("viewer")
        self.sharer = self.user("sharer")
        self.route = Route.objects.create(created_by=self.sharer, distance=3000, briefing="", route=LINE)
        self.shared = SharedRoute.objects.create(route=self.route, shared_by=self.sharer, title="River loop")
        self.url = f"/api/v1/community/routes/{self.shared.id}/leaderboard/"

    def user(self, username):
        return self.User.objects.create_user(username=username, email=f"{username}@test.com", password="password123")

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def add_run(self, user, duration_s, distance_m=3000, days_ago=0, route=None):
        run = RouteRun.objects.create(user=user, route=route or self.route, distance_m=distance_m, duration_s=duration_s)
        RouteRun.objects.filter(id=run.id).update(finished_at=timezone.now() - timedelta(days=days_ago))
        return run

    def board(self):
        response = self.client.get(self.url)
        self.assertEqual(response.status_code, 200)
        return response.data["data"]


class LeaderboardTests(CourseLeaderboardTestBase):
    def test_lists_each_runner_once_by_their_best_completed_time(self):
        fast = self.user("fast")
        slow = self.user("slow")
        self.add_run(fast, 1300, days_ago=3)
        best = self.add_run(fast, 1100, distance_m=3050, days_ago=2)
        self.add_run(fast, 1500, days_ago=1)
        self.add_run(slow, 1400)

        data = self.board()

        self.assertEqual([entry["username"] for entry in data["entries"]], ["fast", "slow"])
        first = data["entries"][0]
        self.assertEqual(first["rank"], 1)
        self.assertEqual(first["run_id"], best.id)
        self.assertEqual(first["duration_s"], 1100)
        self.assertEqual(first["distance_m"], 3050)
        self.assertEqual(first["pace_s_per_km"], 361)
        self.assertEqual(data["runner_count"], 2)
        self.assertEqual(data["completion_distance_m"], 2700)
        self.assertIsNone(data["me"])

    def test_only_runs_covering_ninety_percent_of_the_route_count(self):
        short = self.user("short")
        exact = self.user("exact")
        self.add_run(short, 600, distance_m=2699)
        self.add_run(exact, 1000, distance_m=2700)
        self.add_run(exact, 500, distance_m=1500)

        data = self.board()

        self.assertEqual([(entry["username"], entry["duration_s"]) for entry in data["entries"]], [("exact", 1000)])
        self.assertEqual(data["runner_count"], 1)

    def test_runs_on_other_routes_do_not_count(self):
        other_route = Route.objects.create(distance=3000, briefing="", route=LINE)
        self.add_run(self.user("elsewhere"), 900, route=other_route)

        self.assertEqual(self.board()["entries"], [])

    def test_equal_times_share_a_rank_and_the_earlier_run_is_listed_first(self):
        later = self.user("later")
        earlier = self.user("earlier")
        third = self.user("third")
        self.add_run(later, 1200, days_ago=1)
        self.add_run(earlier, 1200, days_ago=5)
        self.add_run(third, 1300)

        entries = self.board()["entries"]

        self.assertEqual([(entry["username"], entry["rank"]) for entry in entries], [("earlier", 1), ("later", 1), ("third", 3)])

    def test_shows_the_top_ten_and_my_rank_below_them(self):
        for index in range(11):
            self.add_run(self.user(f"runner{index}"), 1000 + index)
        self.add_run(self.viewer, 2000)
        self.add_run(self.viewer, 2500)
        self.log_in(self.viewer)

        data = self.board()

        self.assertEqual(len(data["entries"]), 10)
        self.assertEqual(data["entries"][-1]["rank"], 10)
        self.assertFalse(any(entry["is_me"] for entry in data["entries"]))
        self.assertEqual(data["me"]["rank"], 12)
        self.assertEqual(data["me"]["duration_s"], 2000)
        self.assertTrue(data["me"]["is_me"])
        self.assertEqual(data["runner_count"], 12)

    def test_my_entry_matches_my_row_when_i_am_in_the_top_ten(self):
        self.add_run(self.user("rival"), 1000)
        self.add_run(self.viewer, 1100)
        self.log_in(self.viewer)

        data = self.board()

        self.assertTrue(data["entries"][1]["is_me"])
        self.assertEqual(data["me"], data["entries"][1])

    def test_me_is_empty_until_i_complete_the_course(self):
        self.add_run(self.viewer, 600, distance_m=1000)
        self.log_in(self.viewer)

        self.assertIsNone(self.board()["me"])

    def test_hides_people_i_blocked_and_people_who_blocked_me(self):
        blocked = self.user("blocked")
        blocker = self.user("blocker")
        visible = self.user("visible")
        self.add_run(blocked, 900)
        self.add_run(blocker, 950)
        self.add_run(visible, 1000)
        self.add_run(self.viewer, 1100)
        Block.objects.create(blocker=self.viewer, blocked=blocked)
        Block.objects.create(blocker=blocker, blocked=self.viewer)
        self.log_in(self.viewer)

        data = self.board()

        self.assertEqual([entry["username"] for entry in data["entries"]], ["visible", "viewer"])
        self.assertEqual(data["me"]["rank"], 2)
        self.assertEqual(data["runner_count"], 2)

    def test_blocks_between_other_people_do_not_hide_anyone(self):
        first = self.user("first")
        second = self.user("second")
        self.add_run(first, 900)
        self.add_run(second, 950)
        Block.objects.create(blocker=first, blocked=second)
        self.log_in(self.viewer)

        self.assertEqual([entry["username"] for entry in self.board()["entries"]], ["first", "second"])

    def test_includes_display_name_and_avatar(self):
        runner = self.user("styled")
        Profile.objects.create(user=runner, display_name="Swift", avatar=b"img", avatar_type="image/png", avatar_updated_at=timezone.now())
        self.add_run(runner, 1000)

        entry = self.board()["entries"][0]

        self.assertEqual(entry["display_name"], "Swift")
        self.assertTrue(entry["avatar_url"].startswith(f"api/v1/users/{runner.id}/avatar/?v="))

    def test_uses_a_fixed_number_of_queries(self):
        for index in range(15):
            runner = self.user(f"runner{index}")
            Profile.objects.create(user=runner, display_name=f"Runner {index}")
            for extra in range(3):
                self.add_run(runner, 1000 + index * 10 + extra)
        self.add_run(self.viewer, 5000)
        self.log_in(self.viewer)
        self.client.get(self.url)

        with self.assertNumQueries(7):
            response = self.client.get(self.url)

        self.assertEqual(response.data["data"]["me"]["rank"], 16)

    def test_unknown_route_is_not_found(self):
        self.assertEqual(self.client.get("/api/v1/community/routes/999/leaderboard/").status_code, 404)


class CourseRecordTests(CourseLeaderboardTestBase):
    def record(self, duration_s, distance_m=3000, route=None):
        response = self.client.post(
            RUNS_URL,
            {"route_id": (route or self.route).id, "distance_m": distance_m, "duration_s": duration_s},
            format="json",
        )
        self.assertEqual(response.status_code, 201)
        return response.data["data"]["course_record"]

    def setUp(self):
        super().setUp()
        self.add_run(self.user("leader"), 1000)
        self.log_in(self.viewer)

    def test_first_completion_is_my_first_course_record(self):
        record = self.record(1200)

        self.assertTrue(record["is_first"])
        self.assertTrue(record["is_personal_best"])
        self.assertIsNone(record["improvement_s"])
        self.assertEqual(record["rank"], 2)

    def test_a_faster_run_reports_the_improvement_and_new_rank(self):
        self.record(1200)

        record = self.record(950)

        self.assertFalse(record["is_first"])
        self.assertTrue(record["is_personal_best"])
        self.assertEqual(record["improvement_s"], 250)
        self.assertEqual(record["previous_best_s"], 1200)
        self.assertEqual(record["rank"], 1)

    def test_a_slower_run_is_not_a_personal_best(self):
        self.record(1100)

        record = self.record(1300)

        self.assertFalse(record["is_personal_best"])
        self.assertIsNone(record["improvement_s"])
        self.assertEqual(record["best_duration_s"], 1100)
        self.assertEqual(record["rank"], 2)

    def test_an_incomplete_run_has_no_course_record(self):
        self.assertIsNone(self.record(400, distance_m=1200))

    def test_an_unshared_route_has_no_course_record(self):
        route = Route.objects.create(created_by=self.viewer, distance=3000, briefing="", route=LINE)

        self.assertIsNone(self.record(900, route=route))

    def test_replaying_an_upload_reports_the_same_record(self):
        body = {"route_id": self.route.id, "distance_m": 3000, "duration_s": 1100, "client_id": "run-1"}
        first = self.client.post(RUNS_URL, body, format="json")
        second = self.client.post(RUNS_URL, body, format="json")

        self.assertEqual(second.status_code, 200)
        self.assertEqual(first.data["data"]["course_record"], second.data["data"]["course_record"])
