# Backend Server

Django backend server for the running route application.

## Installation

Create virtual environment:

```bash
python -m venv venv
```

Activate it:

Linux/macOS:

```bash
source venv/bin/activate
```

Windows:

```bash
venv\Scripts\activate
```

Install dependencies:

```bash
pip install -r requirements.txt
```

Run migrations:

```bash
python manage.py migrate
```

Configure the API credentials in a `.env` file in the `backend/` directory. `TMAP_APP_KEY` must belong to an SK Open API app that has the **TMAP pedestrian route guidance** API enabled. The same key is used by the existing place search integration.

```bash
cp .env.example .env
```

Then set `TMAP_APP_KEY` in `.env` to the appKey from the SK Open API dashboard. Never commit `.env`.

Route generation calls `POST https://apis.openapi.sk.com/tmap/routes/pedestrian` from the backend and uses the returned pedestrian LineString as the route geometry. It no longer needs the local OSM street graph or an Overpass download for route generation. Keep the TMAP key on the server; do not put it in the Android app or commit `.env`.

Start server:

```bash
python manage.py runserver
```

The server will be available at:

```
http://127.0.0.1:8000/
```

## Optional product telemetry

Usage telemetry is off by default. A runner must enable **Share usage telemetry** before events are queued or uploaded. The server accepts only allow-listed feature outcomes, operation duration, coarse failure categories, app sessions, app version, and crash/ANR signals. Events are not linked to an account. Exact location, route coordinates, place names/search text, written plans, credentials, device identifiers, error messages, and stack traces are excluded. Standard server access logs can still record connection metadata such as IP addresses.

After applying migrations, staff can view aggregate feature usage, success rates, response times, crash counts, and the ANR event rate at `/telemetry/dashboard/`. Android ANRs are detected from process-exit records on the next app launch. Since events are anonymous, the dashboard shows ANR events per app-session start as an aggregate proxy, not unique sessions affected. The dashboard includes project evaluation targets for success, latency, and an ANR rate below 1%; these are course goals, not production guarantees. Run completion is shown as a diagnostic metric. Events are rate-limited. Schedule the following command (for example, daily) to enforce the 90-day retention period:

```sh
python manage.py purge_telemetry_events --days 90
```

## Activity log

The server keeps a per-account activity log in `ActivityLog`, separate from telemetry. It records these events:

- Sign-ups and log-ins.
- Generated routes: start, destination, requested and actual distance, and preferences.
- Saved and shared routes.
- Finished runs: distance, time, average pace and speed, splits, and the route's endpoints.
- Run ratings and route reviews.
- Posts and comments.
- Group creation, joins, leaves, and messages.
- Follows and unfollows.

Free-run endpoints come from the saved route, which trims the first and last 200 m of the path. Routes generated without logging in are stored with no user. Entries are deleted with the account. The app explains this in Settings and on the sign-up screen.

Staff can browse the log by user and action at `/activity/`. It is also read-only in the Django admin.

The app's custom crash signal captures uncaught Android app crashes without a stack trace or exception message. Android ANRs are reported from `ApplicationExitInfo` on the next launch. Native crashes and ANRs that do not result in a recorded process exit may not be captured; use Android vitals/Play Console for authoritative release-wide diagnostics.

## API Documentation

API schema:

[API Schema](api_schema.md)

