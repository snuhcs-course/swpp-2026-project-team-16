from django.core.management.base import BaseCommand

from api.services.rain_alerts import send_rain_alerts


class Command(BaseCommand):
    help = "Warn members of upcoming meetups when rain or snow is forecast at the meetup time."

    def handle(self, *args, **options):
        alerted = send_rain_alerts()
        self.stdout.write(self.style.SUCCESS(f"Sent rain alerts for {alerted} meetup(s)."))
