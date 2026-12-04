import os

from django.contrib.auth import get_user_model
from django.core.management.base import BaseCommand

DEFAULT_USERNAME = "admin"


class Command(BaseCommand):
    help = "Create the staff account from STAFF_USERNAME, STAFF_EMAIL and STAFF_PASSWORD, and keep it staff."

    def handle(self, *args, **options):
        password = os.getenv("STAFF_PASSWORD", "")
        if not password:
            self.stdout.write("STAFF_PASSWORD is not set; skipping the staff account.")
            return
        username = os.getenv("STAFF_USERNAME", "").strip() or DEFAULT_USERNAME
        email = os.getenv("STAFF_EMAIL", "").strip()
        user, created = get_user_model().objects.get_or_create(username=username)
        user.is_staff = True
        user.is_active = True
        if email:
            user.email = email
        if created:
            user.set_password(password)
        user.save()
        self.stdout.write(f"{'Created' if created else 'Updated'} staff account '{username}'.")
