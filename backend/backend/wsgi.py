"""
WSGI config for backend project.

It exposes the WSGI callable as a module-level variable named ``application``.

For more information on this file, see
https://docs.djangoproject.com/en/6.1/howto/deployment/wsgi/
"""

import os

from django.core.wsgi import get_wsgi_application

os.environ.setdefault('DJANGO_SETTINGS_MODULE', 'backend.settings')

application = get_wsgi_application()

from api.route_algorithm.street_graph import _load_local

_load_local()

from api.services.group_reminders import start_reminder_thread
from api.services.rain_alerts import start_rain_alert_thread
from api.services.weekly_reports import start_weekly_report_thread

start_reminder_thread()
start_rain_alert_thread()
start_weekly_report_thread()
