from django.contrib.auth import get_user_model
from django.core.cache import cache
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase


URL = "/api/v1/users/my_profile/password/"
LOGIN_URL = "/api/v1/auth/login/"


class ChangePasswordTests(APITestCase):
    def setUp(self):
        cache.clear()
        self.user = get_user_model().objects.create_user(username="runner", email="r@test.com", password="old-password")

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def test_changes_the_password_after_checking_the_current_one(self):
        self.log_in(self.user)

        response = self.client.post(URL, {"current_password": "old-password", "new_password": "new-password"}, format="json")

        self.assertEqual(response.status_code, 200)
        self.client.credentials()
        self.assertEqual(self.client.post(LOGIN_URL, {"email": "r@test.com", "password": "new-password"}, format="json").status_code, 200)
        self.assertEqual(self.client.post(LOGIN_URL, {"email": "r@test.com", "password": "old-password"}, format="json").status_code, 401)

    def test_wrong_current_password_or_short_new_password_is_rejected(self):
        self.log_in(self.user)

        wrong = self.client.post(URL, {"current_password": "nope", "new_password": "new-password"}, format="json")
        short = self.client.post(URL, {"current_password": "old-password", "new_password": "short"}, format="json")

        self.assertEqual((wrong.status_code, wrong.data["message"]), (403, "The password is incorrect."))
        self.assertEqual(short.status_code, 400)
        self.user.refresh_from_db()
        self.assertTrue(self.user.check_password("old-password"))

    def test_google_accounts_can_set_a_first_password(self):
        google = get_user_model().objects.create_user(username="google", email="g@test.com")
        google.set_unusable_password()
        google.save()
        self.log_in(google)

        response = self.client.post(URL, {"new_password": "first-password"}, format="json")

        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.data["data"]["has_password"])

    def test_requires_login(self):
        self.assertEqual(self.client.post(URL, {"new_password": "new-password"}, format="json").status_code, 401)
