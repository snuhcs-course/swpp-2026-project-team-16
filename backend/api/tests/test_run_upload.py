from datetime import timedelta

from django.contrib.auth import get_user_model
from django.utils import timezone
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Route, RouteRun


RUNS_URL = "/api/v1/runs/"
LINE = [{"type": "LineString", "coordinates": [[127.0, 37.0], [127.01, 37.01]]}]


class RunUploadTests(APITestCase):
    def setUp(self):
        self.user = get_user_model().objects.create_user(username="runner", email="r@test.com", password="password123")
        self.other = get_user_model().objects.create_user(username="other", email="o@test.com", password="password123")
        self.route = Route.objects.create(created_by=self.user, distance=3000, briefing="Flat", route=LINE)
        self.log_in(self.user)

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def post_run(self, **extra):
        body = {"route_id": self.route.id, "distance_m": 3010, "duration_s": 1200, **extra}
        return self.client.post(RUNS_URL, body, format="json")

    def test_runs_without_a_client_id_are_still_recorded(self):
        first = self.post_run()
        second = self.post_run()

        self.assertEqual(first.status_code, 201)
        self.assertEqual(second.status_code, 201)
        self.assertEqual(RouteRun.objects.filter(user=self.user).count(), 2)
        self.assertIsNone(RouteRun.objects.first().client_id)

    def test_a_repeated_client_id_returns_the_first_run(self):
        first = self.post_run(client_id="run-1")
        second = self.post_run(client_id="run-1", distance_m=9999)

        self.assertEqual(first.status_code, 201)
        self.assertEqual(second.status_code, 200)
        self.assertEqual(first.json()["data"], second.json()["data"])
        run = RouteRun.objects.get(user=self.user)
        self.assertEqual(run.distance_m, 3010)
        self.assertEqual(run.client_id, "run-1")

    def test_a_repeated_free_run_does_not_create_a_second_route(self):
        path = [[127.0, 37.5 + i * 0.0001] for i in range(30)]
        first = self.post_run(route_id=None, path=path, client_id="free-1")
        routes = Route.objects.count()

        second = self.post_run(route_id=None, path=path, client_id="free-1")

        self.assertEqual(second.status_code, 200)
        self.assertEqual(second.json()["data"]["route_id"], first.json()["data"]["route_id"])
        self.assertEqual(Route.objects.count(), routes)

    def test_client_ids_are_scoped_to_the_user(self):
        self.post_run(client_id="shared-id")
        Route.objects.filter(id=self.route.id).update(created_by=self.other)
        self.log_in(self.other)

        response = self.post_run(client_id="shared-id")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(RouteRun.objects.filter(client_id="shared-id").count(), 2)

    def test_invalid_client_ids_are_rejected(self):
        self.assertEqual(self.post_run(client_id=12).status_code, 400)
        self.assertEqual(self.post_run(client_id="x" * 65).status_code, 400)
        self.assertEqual(self.post_run(client_id="").status_code, 400)
        self.assertEqual(RouteRun.objects.count(), 0)

    def test_a_late_upload_keeps_the_time_the_run_finished(self):
        finished = timezone.now() - timedelta(days=2)

        response = self.post_run(client_id="late", finished_at=finished.isoformat())

        self.assertEqual(response.status_code, 201)
        self.assertAlmostEqual(RouteRun.objects.get().finished_at.timestamp(), finished.timestamp(), delta=1)

    def test_out_of_range_or_invalid_finish_times_fall_back_to_now(self):
        for value in ["nope", (timezone.now() + timedelta(days=1)).isoformat(), (timezone.now() - timedelta(days=60)).isoformat()]:
            before = timezone.now()
            response = self.post_run(finished_at=value)

            self.assertEqual(response.status_code, 201)
            run = RouteRun.objects.get(id=response.json()["data"]["id"])
            self.assertGreaterEqual(run.finished_at, before)
