from django.contrib.auth import get_user_model
from django.core.cache import cache
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Profile


REGISTER_URL = "/api/v1/auth/register/"
PROFILE_URL = "/api/v1/users/my_profile/"


class NicknameTests(APITestCase):
    def setUp(self):
        cache.clear()
        User = get_user_model()
        self.alice = User.objects.create_user(username="alice", email="a@test.com", password="password123")
        Profile.objects.create(user=self.alice, display_name="Runner Kim")
        self.bob = User.objects.create_user(username="bob", email="b@test.com", password="password123")

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def register(self, **extra):
        body = {"username": "carol", "email": "c@test.com", "password": "password123", **extra}
        return self.client.post(REGISTER_URL, body, format="json")

    def test_sign_up_with_a_nickname(self):
        response = self.register(display_name="  Dawn Runner ")

        self.assertEqual(response.status_code, 201)
        self.assertEqual(Profile.objects.get(user__username="carol").display_name, "Dawn Runner")

    def test_sign_up_without_a_nickname_still_works(self):
        self.assertEqual(self.register().status_code, 201)

    def test_sign_up_rejects_a_taken_nickname_in_any_case(self):
        for name in ("runner kim", "BOB"):
            response = self.register(display_name=name)
            self.assertEqual(response.status_code, 400)
            self.assertEqual(response.data["message"], "This nickname is already taken.")
        self.assertFalse(get_user_model().objects.filter(username="carol").exists())

    def test_username_cannot_copy_someone_elses_nickname(self):
        response = self.client.post(REGISTER_URL, {"username": "Runner Kim", "email": "x@test.com", "password": "password123"}, format="json")

        self.assertEqual(response.status_code, 400)

    def test_nickname_can_match_your_own_username(self):
        self.assertEqual(self.register(display_name="Carol").status_code, 201)

    def test_editing_profile_rejects_taken_nicknames_but_keeps_your_own(self):
        self.log_in(self.bob)
        taken = self.client.patch(PROFILE_URL, {"display_name": "RUNNER KIM"}, format="json")
        username = self.client.patch(PROFILE_URL, {"display_name": "alice"}, format="json")
        own = self.client.patch(PROFILE_URL, {"display_name": "Bob"}, format="json")

        self.assertEqual(taken.status_code, 400)
        self.assertEqual(username.status_code, 400)
        self.assertEqual(own.status_code, 200)

        self.log_in(self.alice)
        same = self.client.patch(PROFILE_URL, {"display_name": "Runner Kim", "status_message": "hi"}, format="json")
        self.assertEqual(same.status_code, 200)


AVAILABILITY_URL = "/api/v1/auth/availability/"


class NameAvailabilityTests(APITestCase):
    def setUp(self):
        cache.clear()
        User = get_user_model()
        self.alice = User.objects.create_user(username="alice", email="a@test.com", password="password123")
        Profile.objects.create(user=self.alice, display_name="Runner Kim")

    def available(self, **params):
        response = self.client.get(AVAILABILITY_URL, params)
        self.assertEqual(response.status_code, 200)
        return response.data["data"]["available"]

    def test_taken_nicknames_match_nicknames_and_usernames_in_any_case(self):
        self.assertFalse(self.available(nickname=" runner kim "))
        self.assertFalse(self.available(nickname="ALICE"))
        self.assertTrue(self.available(nickname="Dawn Runner"))

    def test_usernames_follow_the_sign_up_rule(self):
        self.assertFalse(self.available(username="alice"))
        self.assertFalse(self.available(username="RUNNER KIM"))
        self.assertTrue(self.available(username="carol"))

    def test_your_own_nickname_is_available_to_you(self):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=self.alice)[0].key}")
        self.assertTrue(self.available(nickname="Runner Kim"))

    def test_needs_exactly_one_non_blank_name(self):
        self.assertEqual(self.client.get(AVAILABILITY_URL).status_code, 400)
        self.assertEqual(self.client.get(AVAILABILITY_URL, {"username": "a", "nickname": "b"}).status_code, 400)
        self.assertEqual(self.client.get(AVAILABILITY_URL, {"nickname": "   "}).status_code, 400)
        self.assertEqual(self.client.get(AVAILABILITY_URL, {"nickname": "x" * 31}).status_code, 400)
