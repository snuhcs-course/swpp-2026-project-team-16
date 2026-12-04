from unittest import mock

from django.contrib.auth import get_user_model
from django.core.management import call_command
from django.test import TestCase


class EnsureStaffAccountTests(TestCase):
    def run_command(self, **env):
        with mock.patch.dict("os.environ", env, clear=False):
            call_command("ensure_staff_account", stdout=mock.MagicMock())

    def test_creates_a_staff_account_that_can_open_the_dashboard(self):
        self.run_command(STAFF_USERNAME="admin", STAFF_EMAIL="staff@test.com", STAFF_PASSWORD="s3cret-pass")

        user = get_user_model().objects.get(username="admin")
        self.assertTrue(user.is_staff)
        self.assertFalse(user.is_superuser)
        self.assertEqual(user.email, "staff@test.com")
        self.assertTrue(self.client.login(username="admin", password="s3cret-pass"))
        self.assertEqual(self.client.get("/telemetry/dashboard/").status_code, 200)

    def test_later_runs_keep_a_password_changed_since(self):
        self.run_command(STAFF_PASSWORD="first-pass")
        user = get_user_model().objects.get(username="admin")
        user.set_password("changed-pass")
        user.save()

        self.run_command(STAFF_PASSWORD="first-pass")

        user.refresh_from_db()
        self.assertTrue(user.check_password("changed-pass"))
        self.assertTrue(user.is_staff)
        self.assertEqual(get_user_model().objects.filter(username="admin").count(), 1)

    def test_does_nothing_without_a_password(self):
        with mock.patch.dict("os.environ", {}, clear=True):
            call_command("ensure_staff_account", stdout=mock.MagicMock())

        self.assertFalse(get_user_model().objects.filter(username="admin").exists())
