from django.core.management.base import BaseCommand

from api.services.weekly_reports import send_weekly_reports


class Command(BaseCommand):
    help = "Send last week's running report to everyone who ran in the past four weeks."

    def add_arguments(self, parser):
        parser.add_argument("--now", action="store_true", help="Send right away instead of waiting for Monday 09:00 KST.")

    def handle(self, *args, **options):
        sent = send_weekly_reports(force=options["now"])
        self.stdout.write(self.style.SUCCESS(f"Sent {sent} weekly report(s)."))
