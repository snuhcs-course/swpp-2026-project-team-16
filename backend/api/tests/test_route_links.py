import json
from unittest import mock

from django.contrib.auth import get_user_model
from django.core.cache import cache
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Route, RouteLink, SharedRoute, TemporaryRoute, UserSavedRoute


LINKS_URL = "/api/v1/routes/links/"
LINE = [{"type": "LineString", "coordinates": [[126.97, 37.57], [126.98, 37.575], [126.99, 37.57]]}]


class RouteLinkTests(APITestCase):
    def setUp(self):
        cache.clear()
        self.user = get_user_model().objects.create_user(username="runner", email="r@test.com", password="password123")
        self.other = get_user_model().objects.create_user(username="other", email="o@test.com", password="password123")
        self.route = Route.objects.create(
            created_by=self.user, distance=3200, briefing="Flat loop by the palace.", route=LINE,
            start_name="광화문역", start_name_en="Gwanghwamun Station",
        )

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def temporary_route(self, user=None):
        return TemporaryRoute.objects.create(user=user, distance=2500, briefing="Short loop.", route=LINE, start_name="시청역")

    def test_a_guest_can_link_a_generated_route_and_anyone_can_open_it(self):
        temporary = self.temporary_route()

        response = self.client.post(LINKS_URL, {"temporary_route_id": temporary.id}, format="json")

        self.assertEqual(response.status_code, 201)
        token = response.data["data"]["token"]
        self.assertEqual(response.data["data"]["path"], f"/r/{token}")
        temporary.refresh_from_db()
        self.assertEqual(temporary.saved_route_id, response.data["data"]["route_id"])
        self.assertIsNone(temporary.saved_route.created_by)

        detail = self.client.get(f"{LINKS_URL}{token}/?language=ko")
        self.assertEqual(detail.status_code, 200)
        data = detail.data["data"]
        self.assertEqual(data["distance"], 2500)
        self.assertEqual(data["route"], LINE)
        self.assertEqual(data["title"], "시청역")
        self.assertIsNone(data["shared_route_id"])

    def test_linking_the_same_route_twice_returns_the_same_token(self):
        self.log_in(self.user)
        first = self.client.post(LINKS_URL, {"route_id": self.route.id}, format="json")
        second = self.client.post(LINKS_URL, {"route_id": self.route.id}, format="json")

        self.assertEqual(first.data["data"]["token"], second.data["data"]["token"])
        self.assertEqual(RouteLink.objects.count(), 1)

    def test_someone_elses_private_route_cannot_be_linked(self):
        self.log_in(self.other)
        self.assertEqual(self.client.post(LINKS_URL, {"route_id": self.route.id}, format="json").status_code, 404)

        UserSavedRoute.objects.create(user=self.other, route=self.route)
        self.assertEqual(self.client.post(LINKS_URL, {"route_id": self.route.id}, format="json").status_code, 201)

    def test_a_community_route_can_be_linked_by_anyone(self):
        shared = SharedRoute.objects.create(route=self.route, shared_by=self.user, title="Palace loop")

        response = self.client.post(LINKS_URL, {"route_id": self.route.id}, format="json")

        self.assertEqual(response.status_code, 201)
        detail = self.client.get(f"{LINKS_URL}{response.data['data']['token']}/").data["data"]
        self.assertEqual(detail["shared_route_id"], shared.id)
        self.assertEqual(detail["title"], "Palace loop")

    def test_someone_elses_temporary_route_cannot_be_linked(self):
        temporary = self.temporary_route(user=self.user)
        self.log_in(self.other)

        self.assertEqual(self.client.post(LINKS_URL, {"temporary_route_id": temporary.id}, format="json").status_code, 404)

    def test_needs_exactly_one_route(self):
        self.log_in(self.user)
        self.assertEqual(self.client.post(LINKS_URL, {}, format="json").status_code, 400)
        both = {"route_id": self.route.id, "temporary_route_id": self.temporary_route().id}
        self.assertEqual(self.client.post(LINKS_URL, both, format="json").status_code, 400)

    def test_unknown_token_is_not_found(self):
        self.assertEqual(self.client.get(f"{LINKS_URL}nope/").status_code, 404)
        self.assertEqual(self.client.get("/r/nope").status_code, 404)

    def test_link_page_opens_the_app_and_falls_back_to_maps(self):
        link = RouteLink.objects.create(route=self.route, token="abc123")

        page = self.client.get("/r/abc123", HTTP_ACCEPT_LANGUAGE="en-US")

        self.assertEqual(page.status_code, 200)
        html = page.content.decode()
        self.assertIn("<h1>Gwanghwamun Station</h1>", html)
        self.assertIn("3.2km", html)
        self.assertIn('href="runtime://r/abc123"', html)
        self.assertIn("intent://r/abc123#Intent;scheme=runtime;package=com.example.runtime;", html)
        self.assertIn("https://www.google.com/maps/dir/?api=1", html)
        self.assertIn('property="og:title"', html)
        self.assertEqual(link.route_id, self.route.id)

    def test_community_page_uses_the_shared_title(self):
        shared = SharedRoute.objects.create(route=self.route, shared_by=self.user, title="Palace loop", description="Good at night")

        page = self.client.get(f"/s/{shared.id}", HTTP_ACCEPT_LANGUAGE="ko-KR")

        self.assertEqual(page.status_code, 200)
        html = page.content.decode()
        self.assertIn("Palace loop", html)
        self.assertIn("Good at night", html)
        self.assertIn(f'href="runtime://s/{shared.id}"', html)
        self.assertIn("RunTime 앱에서 열기", html)
        self.assertEqual(self.client.get("/s/999999").status_code, 404)

    def test_asset_links_list_the_configured_signing_keys(self):
        self.assertEqual(json.loads(self.client.get("/.well-known/assetlinks.json").content), [])

        with mock.patch.dict("os.environ", {"ANDROID_APP_CERT_SHA256": "AA:BB, CC:DD"}):
            statements = json.loads(self.client.get("/.well-known/assetlinks.json").content)

        self.assertEqual(statements[0]["target"]["package_name"], "com.example.runtime")
        self.assertEqual(statements[0]["target"]["sha256_cert_fingerprints"], ["AA:BB", "CC:DD"])
