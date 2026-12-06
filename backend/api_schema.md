# API Routes for backend server

```
/api/v1/
```

## Response format

All API responses use JSON.

status — "success" or "error".
message — describes the result or error.
data — contains the requested or created data when applicable.

Error responses use this shape:

```json
{
    "status": "error",
    "message": "Invalid username or password"
}
```

Note: `GET /api/v1/routes/saved/` is the only endpoint that returns a bare JSON array without `status`/`data`.

## Optional product telemetry

`POST /api/v1/telemetry/events/` accepts a batch of up to 25 opted-in app events. Events are not associated with a user, even when the app has an active login token. Standard web server access logs may still contain connection metadata such as IP addresses. Only the fields below are accepted; unknown keys are rejected.

```json
{
  "events": [
    {
      "event_name": "route_generation",
      "outcome": "succeeded",
      "duration_ms": 2400,
      "app_version": "1.0"
    }
  ]
}
```

Allowed event names: `route_generation`, `place_search`, `authentication`, `pace_plan`, `run_session`, `run_report`, `live_run_coaching`, `app_session`, `app_anr`, and `app_crash`. Operations use `started`, `succeeded`, or `failed`; app sessions use `started`; ANR events use `anr`; crash signals use `crashed`; run sessions use `started`, `completed`, or `failed`. Optional `failure_category` is one of `network`, `server`, `validation`, `no_results`, `permission`, or `unknown` and is accepted only on failed/crashed events. `duration_ms` is limited to 0–600000 and `app_version` to 32 simple characters. Request bodies are limited to 16 KB; a valid batch returns `202` with `{"accepted": <count>}`. The endpoint is rate-limited to 20 requests per minute.

The payload intentionally has no account/device identifier, coordinates, search query, written plan, credentials, exception text, or stack trace. The app sends nothing until the user opts in under Settings. Android ANRs are read from process-exit records on the next app launch. The dashboard reports ANR events divided by app-session starts as an anonymous aggregate proxy; events cannot be attributed to unique affected sessions. Staff can view aggregate usage, outcomes, latency, crashes, and ANRs at `/telemetry/dashboard/`; records should be purged after 90 days with `python manage.py purge_telemetry_events --days 90`.

---

# GeoJSON Format

The API uses GeoJSON format for geographic data.

Coordinates format:

```

[longitude, latitude]

```

Longitude is provided first, latitude second.

## Point

Represents a single location.

Example:

```json
{
    "type": "Point",
    "coordinates": [126.9520, 37.4600]
}
```

Used for:

* starting point
* user location

---

## LineString

Represents a route as a sequence of connected points.

Example:

```json
{
    "type": "LineString",
    "coordinates": [
        [126.9520, 37.4600],
        [126.9535, 37.4615]
    ]
}
```

Used for:

* generated running routes
* map visualization

---


Protected endpoints require user authentication.
Authentication is made by this HTTP Header:

```http
Authorization: Token <user_token>
```

Elevation lookup is available without authentication so guests can view route slopes.
 

---

# Elevation Route

## Get Elevations

### Endpoint

```
POST /api/v1/elevations/
```

### Request

Coordinates use latitude and longitude fields. The backend rounds both values to six decimal places, caches each result in the database, and sends only uncached coordinates to Open-Meteo.

```json
{
    "coordinates": [
        {"latitude": 37.4600, "longitude": 126.9520},
        {"latitude": 37.4610, "longitude": 126.9530}
    ]
}
```

### Response

```json
{
    "status": "success",
    "data": {
        "elevations": [42.0, 43.0]
    }
}
```

Elevation values are returned in the same order as the submitted coordinates. Requests may contain up to 1000 coordinates. Invalid coordinates return `400 Bad Request`; an unavailable elevation provider returns `503 Service Unavailable`.

---

# Authentication Routes

## Register User

### Endpoint

```
POST /api/v1/auth/register/
```

### Request

```json
{
    "username": "anton",
    "email": "anton@test.com",
    "password": "password123"
}
```

### Response

`201 Created`

```json
{
    "status": "success",
    "data": {
        "username": "anton",
        "email": "anton@test.com",
        "token": "189a95d9..."
    }
}
```

### Errors

All errors return `400 Bad Request` with one of these messages:

* `All fields are required`
* `Enter a valid email address`
* `Password must be at least 8 characters`
* `Username already exists`
* `Email already exists` (case-insensitive)

### Description

Creates a new user account.

The endpoint:

* validates user input (trims username and email)
* creates a Django user
* generates an authentication token
* returns the token for future requests

---

## Login User

### Endpoint

```
POST /api/v1/auth/login/
```

### Request

```json
{
    "username": "anton",
    "password": "password123"
}
```

### Response

```json
{
    "status": "success",
    "data": {
        "username": "anton",
        "email": "anton@test.com",
        "token": "189a95d9..."
    }
}
```

Wrong username or password returns `401 Unauthorized`.

### Description

Authenticates an existing user.

The endpoint:

* checks username and password
* returns an existing token or creates a new one
* allows access to protected endpoints

---

## Google Login

### Endpoint

```
POST /api/v1/auth/google/
```

### Request

```json
{
    "credential": "<Google ID token>"
}
```

The ID token comes from Google sign-in on the app. Its audience must be the backend's `GOOGLE_CLIENT_ID` (the web client ID).

### Response

`200 OK` for an existing account, `201 Created` for a new account

```json
{
    "status": "success",
    "data": {
        "username": "anton",
        "email": "anton@test.com",
        "token": "189a95d9..."
    }
}
```

### Errors

* `400 Bad Request`: `Google credential is required`
* `401 Unauthorized`: `Invalid Google credential.` or `A verified Google email is required`
* `409 Conflict`: `Multiple accounts use this email` or `Could not create an account. Please try again.`
* `503 Service Unavailable`: `Google authentication is temporarily unavailable.`

### Description

Logs in with Google, or signs up if no account uses the Google email.

The endpoint:

* verifies the Google ID token
* finds the user whose email matches the Google email (case-insensitive)
* if there is none, creates an account without a password:
  * the username is the part of the email before `@`, with characters other than letters, digits and `.@+-_` removed (`runner` if nothing is left)
  * the nickname is the Google profile name, cut to 30 characters
  * if the username or nickname is already taken (case-insensitive), a number is added, starting from 2
* returns an existing token or creates a new one

---

## Logout

### Endpoint

```
POST /api/v1/auth/logout/
```

### Authentication

Required.

### Response

```json
{
    "status": "success",
    "message": "Logged out successfully."
}
```

Missing or invalid token returns `401 Unauthorized`.

### Description

Deletes the user's token. Each user has one token, so this logs the user out on every device.

---

## Request Password Reset

### Endpoint

```
POST /api/v1/auth/password-reset/
```

### Request

```json
{
    "email": "anton@test.com"
}
```

### Response

`200 OK`

```json
{
    "status": "success",
    "message": "If an account uses this email, we sent a reset code."
}
```

### Errors

* `400 Bad Request`: `Enter a valid email address`
* `429 Too Many Requests`: more than 5 requests per hour from one IP

### Description

Emails a 6-digit code for resetting the password.

The endpoint:

* finds the account whose email matches (case-insensitive) and that has a password (Google-only accounts are skipped)
* deletes the account's older codes and creates a new one that expires in 10 minutes
* stores only a hash of the code
* writes the email in Korean or English from `Accept-Language` (Korean by default)
* returns the same response whether or not an account was found, so the endpoint does not reveal which emails are registered

Without the `EMAIL_HOST` environment variable, the email is printed to the server log instead of being sent.

---

## Confirm Password Reset

### Endpoint

```
POST /api/v1/auth/password-reset/confirm/
```

### Request

```json
{
    "email": "anton@test.com",
    "code": "123456",
    "new_password": "new-password123"
}
```

### Response

`200 OK`

```json
{
    "status": "success",
    "message": "Your password has been reset."
}
```

### Errors

* `400 Bad Request`: `All fields are required`, `Password must be at least 8 characters` or `The code is invalid or has expired.`
* `429 Too Many Requests`: more than 10 requests per hour from one IP

### Description

Sets a new password with the emailed code.

The endpoint:

* checks the latest unused, unexpired code for the account
* allows at most 5 wrong codes, after which the code stops working and a new one must be requested
* applies the same password rule as sign-up
* sets the new password and marks the code as used
* deletes the account's token, so every device is logged out

---

# User Routes

## Get User Profile

### Endpoint

```
GET /api/v1/users/my_profile/
```

### Authentication

Required.

Header:

```http
Authorization: Token <user_token>
```

### Response

```json
{
    "status": "success",
    "data": {
        "username": "anton",
        "email": "anton@test.com"
    }
}
```

### Description

Returns information about the currently authenticated user.

The endpoint:

* identifies the user using the token
* returns user profile information

---

# Route Generation

## Generate Running Route

### Endpoint

```
POST /api/v1/routes/generate/
```

### Authentication

Optional.

Header:

```http
Authorization: Token <user_token>
```

If the token is sent, the temporary route is linked to that user.
Only a temporary route linked to the user can be saved later with `POST /api/v1/routes/saved/`,
so send the token if the route may be saved.

### Request

```json
{
    "starting_point": {
        "type": "Point",
        "coordinates": [
            126.9520,
            37.4600
        ]
    },
    "end_point": {
        "type": "Point",
        "coordinates": [
            126.9636,
            37.4766
        ]
    },
    "starting_point_name": "코엑스",
    "end_point_name": "강남역[수도권2호선]",
    "distance": 5000,
    "language": "ko",
    "variation": 0
}
```


`starting_point` is required.

`starting_point_name` and `end_point_name` are optional display names (up to 100 characters each).
They are stored with the route and returned by the saved route endpoints.

`end_point` is optional. If it is omitted, the route ends at `starting_point` (a loop).
It is validated the same way as `starting_point`, and must not be the same place as `starting_point`.

The backend requests pedestrian routes from the TMAP Open API and uses its walking-route geometry.
Loop and point-to-point candidates pass their generated waypoints to the pedestrian route endpoint;
the returned `distance` is the provider's route distance and can differ from the requested distance.

Errors from route generation:

* `400 Bad Request` with a `message` when no route can be made (for example, start and end are the same point,
  or no route within 50% of the requested distance exists)
* `503 Service Unavailable` when TMAP pedestrian routing is unavailable, times out, or returns no usable walking geometry

`distance` is in meters and must be an integer of at least 500. Values below 500 return `400 Bad Request`.

`variation` is optional and defaults to `0`. It accepts an integer from `0` to `7`; each value shifts
the route-generation waypoint angles to provide a different set of route candidates when the user
requests regeneration.

`language` is optional: `"ko"` (default) or `"en"`. The `briefing` is written in this language.
Any other value returns `400 Bad Request`.

### Response

```json
{
    "status": "success",
    "data": {
        "temporary_route_id": 1,
        "route": {
            "distance": 5000,
            "briefing": "A running route around Seoul National University.",
            "route": [
                {
                    "type": "LineString",
                    "coordinates": [
                        [126.9520, 37.4600],
                        [126.9535, 37.4615]
                    ]
                }
            ],
            "is_shortest_path": false,
            "traffic_light_count": 2,
            "elevation_gain_m": 25,
            "score": 47.5
        },
        "options": [
            {"temporary_route_id": 1, "route": {"...": "same as route above"}},
            {"temporary_route_id": 2, "route": {"...": "second option"}},
            {"temporary_route_id": 3, "route": {"...": "third option"}}
        ]
    }
}
```

`options` has up to 3 routes, best first. `temporary_route_id` and `route` at the top level are the same as `options[0]`. Each option has its own `temporary_route_id` and can be saved separately.

Options are ranked by a score (lower is better):

```
score = 1.0 x elevation_gain_m + 10 x signalized crossing events + 5 x distance error (%)
```

Only candidates within 15% of the requested distance are ranked; if none are, the closest one is returned alone.

`traffic_light_count` is th`traffic_light_count` is an integer when the entire route is within the Seoul signalized-crosswalk inventory coverage. It is `null` when any part of the route is outside that coverage. The field name is retained for API compatibility. When the count is `null`, the briefing omits it.

`elevation_gain_m` comes from the Open-Meteo Elevation API. It is `null` when the lookup fails; the route is still returned and the briefing omits elevation. The briefing includes the available route data and uphill sections.

Use `temporary_route_id` to save the route.

`is_shortest_path` is `true` when `end_point` cannot be reached within the requested `distance`.
In that case the shortest street path is returned, so `distance` is longer than requested.

### Description

Generates a new running route based on:

* starting location
* requested distance

The endpoint:

* receives a GeoJSON Point
* generates route geometry
* creates a temporary route
* returns route information with LLM briefing

---

# Places

## Search Places

### Endpoint

```
GET /api/v1/places/search/?q=<keyword>&language=<ko|en>
```

### Authentication

Not required.

### Request

`q` is the place keyword (for example `삼각지`). It is required and must be 50 characters or fewer.

`language` is optional: `"ko"` (default) or `"en"`.

* `"ko"`: results come from TMAP.
* `"en"`: results come from Google Places Text Search in English (for example `Seoul National University`, `1 Gwanak-ro, Gwanak-gu, Seoul`). The same search runs in Korean at the same time, and `name_ko` / `address_ko` come from the Korean result with the same Google place ID. They are `null` when there is no match.
* If `GOOGLE_PLACES_API_KEY` is not set or Google Places fails, `"en"` falls back to TMAP results translated by Gemini. This is much slower (several seconds).

### Response

```json
{
    "status": "success",
    "data": [
        {
            "name": "삼각지(전쟁기념관)역[수도권4호선]",
            "address": "서울 용산구 한강대로 180",
            "point": {
                "type": "Point",
                "coordinates": [126.97291133, 37.53443005]
            }
        }
    ]
}
```

`data` is an empty list when nothing matches. Up to 5 places are returned.
Use `point` as `starting_point` or `end_point` in `POST /api/v1/routes/generate/`.

Errors:

* `400 Bad Request` when `q` is missing or too long, or `language` is not supported
* `503 Service Unavailable` when the place search service cannot be reached

### Description

Searches places by keyword using the TMAP POI search API (Korean) or Google Places Text Search (English, biased to 50 km around central Seoul).
The keys stay on the server (`TMAP_APP_KEY` and `GOOGLE_PLACES_API_KEY` in `.env`).

---

# Saved Routes

## Get Saved Routes

### Endpoint

```
GET /api/v1/routes/saved/
```

### Authentication

Required.

Header:

```http
Authorization: Token <user_token>
```

### Response

Bare JSON array (no `status`/`data` wrapper).

```json
[
    {
        "id": 1,
        "name": "",
        "distance": 5000,
        "briefing": "Running route around Seoul National University.",
        "route": [],
        "start_name": "코엑스",
        "end_name": "강남역[수도권2호선]",
        "created_by": "anton",
        "saved_at": "2026-10-02T12:00:00Z"
    }
]
```

### Description

Returns all routes saved by the current user.

The endpoint:

* filters routes by authenticated user
* returns saved route information
* includes route geometry and metadata

---

## Save Route

### Endpoint

```
POST /api/v1/routes/saved/
```

### Authentication

Required.

Header:

```http
Authorization: Token <user_token>
```

### Request (temporary route)

```json
{
    "temporary_route_id": 1
}
```

or:

```json
{
    "route_id": 5
}
```

`name` is optional in both requests (up to 255 characters). If it is missing or blank, the route is saved with an empty name, and the app shows "start -> end [distance]" instead. Saving a route that is already saved with `route_id` keeps its name unless a new `name` is sent.

### Response

`201 Created`

With `temporary_route_id`:

```json
{
    "status": "success",
    "message": "Temporary route saved successfully.",
    "route_id": 5
}
```

With `route_id` (no `route_id` in the response):

```json
{
    "status": "success",
    "message": "Route saved successfully."
}
```

Saving a route that is already saved returns `200 OK` with `Saved route name updated successfully.` (when `name` is sent) or `Route already saved.`

A temporary route that doesn't exist or isn't linked to the user returns `404 Not Found`.
After saving, the temporary route is deleted.

### Description

Saves a route to the user's personal route list.

The endpoint supports:

* saving a generated temporary route
* saving an existing route

The saved route becomes associated with the authenticated user.

---

## Get Saved Route Details

### Endpoint

```
GET /api/v1/routes/saved/<route_id>/
```

### Authentication

Required.

Header:

```http
Authorization: Token <user_token>
```

### Response

```json
{
    "status": "success",
    "data": {
        "id": 5,
        "name": "Morning Han River run",
        "distance": 5000,
        "briefing": "Running route around Seoul National University.",
        "route": [],
        "start_name": "코엑스",
        "end_name": "강남역[수도권2호선]",
        "created_by": "anton",
        "saved_at": "2026-10-02T12:00:00Z"
    }
}
```

### Description

Returns details of one saved route.

The endpoint:

* checks route ownership
* returns route information
* returns saved timestamp

---

## Rename Saved Route

### Endpoint

```
PATCH /api/v1/routes/saved/<route_id>/
```

### Authentication

Required.

### Request

```json
{
    "name": "Morning Han River run"
}
```

### Response

```json
{
    "status": "success",
    "message": "Saved route name updated.",
    "data": {
        "id": 5,
        "name": "Morning Han River run"
    }
}
```

A blank name returns `400 Bad Request` with `A route name is required.`, and a name longer than 255 characters returns `400` with `The name must be 255 characters or fewer.`

---

## Delete Saved Route

### Endpoint

```
DELETE /api/v1/routes/saved/<route_id>/
```

### Authentication

Required.

Header:

```http
Authorization: Token <user_token>
```

### Response

```json
{
    "status": "success",
    "message": "Route deleted successfully."
}
```

### Description

Removes a route from the user's saved routes.

The endpoint:

* verifies that the route belongs to the user
* deletes the saved relationship
* keeps the original route data unchanged

---

# Run Coach

Run types are `recovery`, `easy`, `long`, `tempo` and `interval`. Paces are seconds per km.

## Running Style

### Endpoint

```
GET /api/v1/users/my_profile/running_style/
PUT /api/v1/users/my_profile/running_style/
```

### Authentication

Required.

### Request (PUT)

```json
{
    "purpose": "fitness",
    "run_types": ["easy", "recovery"],
    "comfortable_pace_s": 390,
    "weekly_runs": 3,
    "note": "I like short morning runs and avoid hills"
}
```

`purpose` is `fitness`, `race`, `weight` or null. `comfortable_pace_s` is 180 to 900 or null. `weekly_runs` is 1 to 7 or null. `note` is up to 200 characters.

### Response

Returns the saved style in `data`.

---

## Plan Today's Run

### Endpoint

```
POST /api/v1/runs/plan/
```

### Authentication

Optional. When logged in, the runner's style is used.

### Request

```json
{
    "text": "Legs are heavy after yesterday's intervals. Just an easy 5 km",
    "distance_m": 5000
}
```

`text` is required, up to 200 characters. `distance_m` is used when the text names no distance.

### Response

```json
{
    "status": "success",
    "data": {
        "run_type": "recovery",
        "distance_m": 5000,
        "pace_min_s": 410,
        "pace_max_s": 440,
        "intensity": "Very easy, you can hold a conversation",
        "route_preferences": ["flat"],
        "summary": "Heavy legs after intervals, so an easy recovery run.",
        "condition": "low",
        "focus": "finish",
        "coach_note": "Heavy legs, just finish"
    }
}
```

### Description

The LLM only reads the text into a run type, distance, route preferences, pace sections, and the runner's condition and focus. The pace range is computed by the server from the selected range, or from the run type and the runner's comfortable pace.

- `condition` is `low`, `good` or null. `low` moves both pace edges 30 s/km slower.
- `focus` is `finish`, `time` or null. `finish` moves the slow edge another 30 s/km slower.
- Pace sections the runner wrote are kept as written.
- `coach_note` is a short restatement of the goal for the live coach and the run report.

If the LLM fails, keywords in the text are used instead.

---

## Live Kilometer Coaching

### Endpoint

```
POST /api/v1/runs/live-coaching/
```

### Authentication

Optional. Requests are rate-limited to 12 per minute per user or client IP.

### Request

```json
{
    "completed_km": 2,
    "distance_m": 2010,
    "elapsed_s": 740,
    "split_paces_s": [360, 380],
    "plan": {
        "distance_m": 5000,
        "pace_min_s": 360,
        "pace_max_s": 390,
        "pace_segments": [
            {"start_m": 0, "end_m": 2000, "pace_min_s": 360, "pace_max_s": 380},
            {"start_m": 2000, "end_m": 5000, "pace_min_s": 370, "pace_max_s": 390}
        ]
    },
    "next_target_pace_min_s": 370,
    "next_target_pace_max_s": 390,
    "upcoming_hills": [{"distance_ahead_m": 180, "length_m": 300}]
}
```

`completed_km` is between 1 and 60. `split_paces_s` contains the completed kilometer paces in seconds per kilometer. `plan` may be null. `plan` may also carry `condition`, `focus` and `coach_note` from the run plan; when the focus is finishing or the condition is low, the coach does not suggest running faster than the target. The next target pace values must both be provided or both be null. `upcoming_hills` contains up to five nearby uphill sections. No GPS coordinates are sent.

### Response

```json
{
    "status": "success",
    "data": {"message": "다음 구간은 목표 범위 안에서 차분하게 이어가세요."}
}
```

The message is one or two short sentences for text-to-speech. Provider failures return `503`; the app skips the AI cue while keeping the kilometer summary available.

---

## Record Run

### Endpoint

```
POST /api/v1/runs/
```

### Request

Existing fields plus these optional ones:

```json
{
    "plan": { "run_type": "recovery", "distance_m": 5000, "pace_min_s": 375, "pace_max_s": 405 },
    "splits": [392, 381, 366, 358, 371],
    "off_route_count": 1,
    "off_route_seconds": 40
}
```

`splits` holds the seconds for each full kilometer.

---

## Run Report

### Endpoint

```
GET /api/v1/runs/<run_id>/report/
```

### Authentication

Required. Only the runner can read the report.

### Response

```json
{
    "status": "success",
    "data": {
        "distance_m": 5000,
        "duration_s": 1868,
        "average_pace_s": 374,
        "splits": [
            { "km": 1, "distance_m": 1000, "pace_s": 392, "status": "in_range", "diff_s": 0 },
            { "km": 3, "distance_m": 1000, "pace_s": 366, "status": "fast", "diff_s": 9 }
        ],
        "in_range_count": 2,
        "off_route_count": 1,
        "off_route_seconds": 40,
        "plan": { "run_type": "recovery", "distance_m": 5000, "pace_min_s": 375, "pace_max_s": 405 },
        "comment": "You held the recovery pace for the first 2 km...",
        "recommendation": {
            "rest_days": 2,
            "reason": "...",
            "plan": { "run_type": "easy", "distance_m": 6000, "pace_min_s": 380, "pace_max_s": 410 }
        },
        "language": "en",
        "run_id": 42,
        "finished_at": "2026-11-30T07:12:03+09:00",
        "split_durations": [392, 381, 366, 358, 371],
        "rating": 4
    }
}
```

### Description

`run_id`, `finished_at`, `split_durations` (seconds for each full kilometer, as recorded) and `rating` (null when not rated) are read from the run on every request and are not stored in the report. The app uses them to show the report again from the report archive.

All numbers are computed by the server. The LLM writes the comment and picks the next run's type, distance and rest days, using the runner's style and runs from the last 14 days. The next run's pace is computed by the server. If the LLM fails, rule-based text and choices are used. The report is generated once per language and stored with the run.

---

## Report Archive

### Endpoint

```
GET /api/v1/runs/reports/
```

### Authentication

Required.

### Response

```json
{
    "status": "success",
    "data": [
        {
            "run_id": 42,
            "finished_at": "2026-11-30T07:12:03+09:00",
            "distance_m": 5000,
            "duration_s": 1868,
            "average_pace_s": 374,
            "route_distance": 5000,
            "start_name": "Yeouinaru Station",
            "end_name": "",
            "shared_title": "",
            "source": "generated",
            "run_type": "recovery",
            "in_range_count": 2,
            "judged_split_count": 5,
            "comment": "You held the recovery pace for the first 2 km..."
        }
    ]
}
```

### Description

Lists the user's runs that already have a report, newest first. A run gets a report the first time its report is opened. `run_type` is null when the run had no plan, and `judged_split_count` is 0 then. `comment` is in the language the report was last generated in. Open a report with `GET /api/v1/runs/<run_id>/report/`.


---

## Route Links

Links that open a route in the app. They can be sent to other apps.

### Create a link

```
POST /api/v1/routes/links/
```

Authentication is optional. Send exactly one of the two IDs:

```json
{ "temporary_route_id": 128 }
```

```json
{ "route_id": 42 }
```

- `temporary_route_id`: a generated route. Guests can link routes generated without an account. Logged-in users can also link their own generated routes. The generated route is kept as a route, the same way as when it is run or shared.
- `route_id`: a route the user made, saved or ran, or any community route.
- Each route has one link. Linking it again returns the same token.
- The endpoint is rate-limited to 60 requests per hour per client.

```json
{
    "status": "success",
    "data": { "token": "8UQ64b2jDYA", "path": "/r/8UQ64b2jDYA", "route_id": 42 }
}
```

The app builds the full link from its server address and `path`, for example `https://runtime-backend.onrender.com/r/8UQ64b2jDYA`.

### Read a link

```
GET /api/v1/routes/links/<token>/
```

No authentication. Returns `404` for an unknown token.

```json
{
    "status": "success",
    "data": {
        "token": "8UQ64b2jDYA",
        "route_id": 42,
        "title": "Gwanghwamun Station",
        "distance": 3180,
        "briefing": "...",
        "start_name": "Gwanghwamun Station",
        "end_name": "",
        "source": "generated",
        "route": [{ "type": "LineString", "coordinates": [[126.97, 37.57], [126.98, 37.575]] }],
        "shared_route_id": null
    }
}
```

`title` is the community title when the route is shared to the community. Otherwise it is the start and end names. `shared_route_id` is set when the route is in the community.

### Link pages

```
GET /r/<token>
GET /s/<shared_route_id>
```

These are HTML pages for people who open the link:

- `/r/` is for a route link and `/s/` is for a community route.
- Each page shows the title, distance and briefing, plus Open Graph tags for link previews in chat apps.
- **Open in RunTime** opens `runtime://r/<token>` or `runtime://s/<id>`. On Android it uses an `intent://` link whose fallback is Google Maps walking directions.
- **View in Google Maps** opens the same directions.
- The language follows the `language` query parameter or `Accept-Language`.

### Android App Links

```
GET /.well-known/assetlinks.json
```

The response lists the signing certificate fingerprints from `ANDROID_APP_CERT_SHA256`, separated by commas, for the package in `ANDROID_APP_PACKAGE` (default `com.example.runtime`). Android uses it to open `/r/` and `/s/` links in the app without the browser. When the variable is empty, the response is `[]`.

---

# Follow

## User Profile

```
GET /api/v1/users/<username>/profile/
```

Authentication optional. Returns `username`, `display_name`, `status_message`, `avatar_url`, `is_me`, `follower_count`, `following_count`, `is_following`, `is_blocked` (whether the viewer blocked this user), and up to 20 each of:

* `shared_routes`: routes the user shared
* `groups`: upcoming groups the user hosts
* `posts`: posts the user wrote with their name shown (anonymous posts are never included)

When `is_blocked` is true the three lists are empty.

Optional `tz` query parameter (IANA time zone, default `Asia/Seoul`) is used for the month and streak. The response also has `activity_summary`, which is null when the user turned off `show_activity_summary` or when either user has blocked the other. The owner always gets their own summary. Otherwise it contains:

* `public`: the owner's `show_activity_summary` setting
* `month_distance_m`, `month_runs`: this calendar month
* `total_distance_m`: all time
* `current_streak`: consecutive running days ending today or yesterday
* `badges`: up to 3 most recently earned badges, each with `id`, `title`, `description`, `earned_at`

## My Activity Summary

```
GET /api/v1/users/my_profile/activity_summary/?tz=Asia/Seoul
```

Login required. Returns the same `activity_summary` object for yourself. Toggle visibility with `PATCH /api/v1/users/my_profile/` and `{"show_activity_summary": false}`; `GET /api/v1/users/my_profile/` returns `show_activity_summary`.

## Follow / Unfollow

```
POST   /api/v1/users/<username>/follow/
DELETE /api/v1/users/<username>/follow/
```

Authentication required. Returns `follower_count`, `following_count` and `is_following` of the target user. Following twice is a no-op. Following yourself returns 400. Following returns 403 when either user has blocked the other.

## Followers / Following

```
GET /api/v1/users/<username>/followers/
GET /api/v1/users/<username>/following/
```

Each item has `username`, `display_name`, `avatar_url`, `is_following` (whether the viewer follows them) and `is_me`.

## Following Filters

Authentication required for each:

* `GET /api/v1/community/routes/?filter=following`: routes shared by people you follow (works with `sort`)
* `GET /api/v1/groups/?filter=following`: upcoming groups hosted by people you follow
* `GET /api/v1/board/posts/?filter=following`: named posts by people you follow; anonymous posts are excluded

`GET /api/v1/users/my_profile/` now also returns `follower_count` and `following_count`.

---

# Blocks

## Block / Unblock

```
POST   /api/v1/users/<username>/block/
DELETE /api/v1/users/<username>/block/
```

Authentication required. Returns `follower_count`, `following_count`, `is_following` and `is_blocked` of the target user. Blocking twice is a no-op. Blocking yourself returns 400 and a missing user returns 404.

Blocking removes follows in both directions, pending group invites and run kudos between the two users. Neither user can follow the other and the blocked user can't invite the blocker to a group until the block is removed.

## My Blocked Users

```
GET /api/v1/users/my_profile/blocks/
```

Authentication required. Newest first, each with `username`, `display_name`, `avatar_url` and `blocked_at`.

## Effects for the Blocker

* Board posts and comments by blocked users are left out of lists and details, and `comment_count` skips their comments. Their posts return 404.
* Group chat messages from blocked users are left out. Groups you both belong to are not changed.
* Shared routes by blocked users are left out of `GET /api/v1/community/routes/`, and their reviews are left out of review lists.
* No notifications are created when a blocked user follows, invites, likes, comments, reviews or messages you.

The blocked user is not told and still sees your content.

---

# Friend Feed

## Feed

```
GET /api/v1/feed/?limit=20&before=<run id>
```

Authentication required. Finished runs by people you follow, newest first. `limit` defaults to 20 (max 50). Pass the previous page's `next_before` as `before` to get the next page; `next_before` is null on the last page. Your own runs, runs by users with `share_runs` off and runs by users blocked in either direction are left out.

Each item has `id`, `user` (`username`, `display_name`, `avatar_url`), `finished_at`, `distance_m`, `duration_s`, `average_pace_s_per_km`, `start_name`, `end_name`, `shared_title`, `path` (at most 120 `[lng, lat]` points), `kudos_count` and `has_kudos`.

## Kudos

```
GET    /api/v1/runs/<run_id>/kudos/
POST   /api/v1/runs/<run_id>/kudos/
DELETE /api/v1/runs/<run_id>/kudos/
```

Authentication required. POST gives kudos (once per user) and DELETE removes yours; both return `id`, `kudos_count` and `has_kudos`. Giving kudos to your own run returns 400. Giving kudos to a blocked user, a user with `share_runs` off or someone you don't follow returns 403. Giving kudos sends the owner a `run_kudos` notification.

GET lists who gave kudos (`username`, `display_name`, `avatar_url`, `is_following`, `is_me`). The owner can always see it; anyone else needs to be allowed to give kudos or gets 404. Blocked users are left out. `GET /api/v1/runs/` includes `kudos_count` for your own runs.

## Privacy

```
GET /api/v1/users/my_profile/privacy/
PUT /api/v1/users/my_profile/privacy/
```

Authentication required. `{"share_runs": true}` (default) shows your runs to followers in the feed; `false` hides them and stops new kudos.

---

# Group Invites

Members of a group can invite people who follow each other with them (mutual followers). An invited person can join the group without its password.

## Invitable Friends

```
GET /api/v1/groups/<group_id>/invites/
```

Members only. Lists your mutual followers with `username`, `display_name`, `is_member` and `is_invited`.

## Invite

```
POST /api/v1/groups/<group_id>/invites/
```

Members only. Body: `{"username": "friend"}`. The invitee must be a mutual follower, not already a member, and the group must still be open. Inviting the same person twice keeps one invite.

## My Invites

```
GET /api/v1/invites/
```

Your invites to groups that have not started yet, each with `id`, `inviter`, `created_at` and `group`.

## Accept / Decline

* Accept by joining: `POST /api/v1/groups/<group_id>/membership/` with no password. The invite is removed after joining.
* Decline: `DELETE /api/v1/invites/<invite_id>/`

Group data includes `my_invite_id` when you are invited and not yet a member. `GET /api/v1/users/my_profile/` includes `invite_count`.

---

# Running Clubs

A club is a lasting group of runners. Club members schedule regular meetups (ordinary groups linked to the club) and review them afterwards.

## List / Create Clubs

```
GET  /api/v1/clubs/?filter=all|mine&q=<text>
POST /api/v1/clubs/
```

`filter=all` (default) lists every club, most members first, leaving out clubs owned by people you blocked. `filter=mine` (authentication required) lists the clubs you joined by name. `q` matches the name, area or description.

Each club has `id`, `name`, `description`, `area`, `owner`, `member_count`, `upcoming_meetup_count`, `is_member`, `is_owner` and `created_at`.

Creating requires authentication. Body: `{"name": "Dawn Runners", "description": "", "area": "Yeouido"}`. `name` is 1 to 40 characters, `description` up to 300 and `area` up to 30. The creator becomes the owner and first member. Returns the club detail with 201.

## Club Detail / Delete

```
GET    /api/v1/clubs/<club_id>/
DELETE /api/v1/clubs/<club_id>/
```

The detail adds `members` (usernames), `upcoming_meetups` (soonest first) and `past_meetups` (latest 20), each meetup in the group list format. Members and meetups hosted by people you blocked are left out. Only the owner can delete a club; its meetups stay as regular groups.

## Join / Leave

```
POST   /api/v1/clubs/<club_id>/membership/
DELETE /api/v1/clubs/<club_id>/membership/
```

Authentication required. Returns the club detail. Joining twice returns 400 and joining returns 403 when you and the owner have blocked each other. The owner can't leave (400).

## Club Meetups

Create a meetup with `POST /api/v1/groups/` and `"club_id": <club_id>` in the body. Only club members can do this (403 otherwise, 404 for a missing club). Every other club member gets a `club_meetup` notification. Group data includes `club_id` and `club_name` (both `null` for regular groups).

## Meetup Reviews

```
GET    /api/v1/groups/<group_id>/reviews/
POST   /api/v1/groups/<group_id>/reviews/
PATCH  /api/v1/group_reviews/<review_id>/
DELETE /api/v1/group_reviews/<review_id>/
GET    /api/v1/clubs/<club_id>/reviews/
```

Any group (club meetup or not) can be reviewed by its members once it has started. Body: `{"rating": 1-5, "comment": "up to 300 characters"}`. One review per person (409 for a second one). Each review has `id`, `rating`, `comment`, `author`, `created_at`, `edited` and `is_mine`. Reviews of private groups are only shown to members, and reviews by blocked users are left out. Group detail includes `can_review` when you may post a review.

The club list adds `meetup_id`, `meetup_title` and `meetup_meet_at` to each review and returns the latest 100 across the club's meetups.

---

# Notifications

Notification types: `follow`, `group_invite`, `group_join`, `group_message`, `group_cancelled`, `group_reminder`, `post_like`, `post_comment`, `route_review`, `run_kudos`, `club_meetup`, `weekly_report`, `group_weather`. When a type is turned off in the user's settings, that notification is not created at all: it is neither stored for the in-app list (so it does not add to the unread count) nor pushed. Notifications created before the type was turned off stay in the list. For enabled types the notification is stored for the in-app list, and a phone push is also sent when the server has `FIREBASE_CREDENTIALS`.

## List

```
GET /api/v1/notifications/
```

Returns `unread_count` and the latest 50 `items`, each with `id`, `kind`, `title`, `body` (in the request language), `actor`, `group_id`, `post_id`, `shared_route_id`, `read` and `created_at`. Anonymous commenters are shown as "Someone".

## Mark Read

```
POST /api/v1/notifications/read/
```

Body `{"id": 3}` marks one notification; an empty body marks all. Returns the new `unread_count`.

## Settings

```
GET /api/v1/users/my_profile/notification_settings/
PUT /api/v1/users/my_profile/notification_settings/
```

A map of type to `true`/`false`. Every type is on by default. PUT accepts a partial map. A type set to `false` is neither stored nor pushed; there is no separate "all" key, so turning everything off means sending `false` for every type.

## Devices

```
POST   /api/v1/devices/
DELETE /api/v1/devices/
```

Body `{"token": "<FCM registration token>"}`. POST registers the token for the current user and remembers the request language for push text. DELETE removes it (sent on logout).

## Delete Account

```
DELETE /api/v1/users/my_profile/
```

Body `{"password": "..."}` for accounts with a password. Accounts created with Google sign-in have no password and need no body. Deletes the user and everything they own.

`GET /api/v1/users/my_profile/` now also returns `unread_notification_count` and `has_password`.

---

# Weather Briefing

```
GET /api/v1/weather/?lat=37.5665&lng=126.978
```

No login needed. Uses Open-Meteo (no API key) for the current weather, the highest chance of rain in the next 6 hours, and current PM10 / PM2.5. Results are cached for 10 minutes per area (about 5 km).

### Response

```json
{
    "status": "success",
    "data": {
        "temperature": 9.0,
        "apparent_temperature": 7.4,
        "humidity": 77,
        "wind_speed": 0.7,
        "precipitation_probability": 10,
        "condition": "partly_cloudy",
        "condition_label": "구름 조금",
        "weather_tip": "달리기 좋은 날씨예요.",
        "pm10": 64,
        "pm2_5": 49,
        "air_grade": "bad",
        "air_label": "나쁨",
        "air_tip": "미세먼지가 나빠요. 짧게 달리거나 마스크를 챙기세요.",
        "observed_at": "2026-11-11T10:45"
    }
}
```

`wind_speed` is in m/s. `air_grade` is `good`, `moderate`, `bad` or `very_bad`, using the Korean standard (PM10 30/80/150, PM2.5 15/35/75 µg/m³) and taking the worse of the two. Air fields are null when air quality data is unavailable. Labels and tips follow the request language. Returns 400 for invalid coordinates and 503 when the weather service is down.

---

# Route Recommendations

## Sorts

`GET /api/v1/community/routes/?sort=<sort>` now accepts:

* `recommended`: personalized order (see below). Optional `lat` and `lng` for the viewer's current location.
* `popular`: runs in the last 30 days plus twice the review count, then total runs, then newest.
* `latest`, `rating`, `reviews`: unchanged.

With `sort=recommended` each item also has `distance_from_me_m` (or null) and `recommend_reason`, a short sentence in the request language.

## How "recommended" scores a route

Each route gets up to four scores between 0 and 1, combined as a weighted average of the ones available:

| Factor | Weight | Score |
|---|---|---|
| Rating | 0.35 | Bayesian average of reviews (prior 3.5 from 3 reviews), scaled from 1–5 to 0–1 |
| Popularity | 0.20 | log(1 + recent runs + 2 × reviews), relative to the most popular route |
| Nearby | 0.25 | exp(−km / 3) from the viewer's location, or from the center of the routes they have run |
| Distance fit | 0.20 | Gaussian around the viewer's preferred distance |

The preferred distance and its spread come from the viewer's runs and reviews. Each one counts with weight `max(0, stars − 2)`, or 1 when a run has no rating, so routes rated 1–2 stars pull nothing. Routes the viewer already ran are multiplied by 0.85 and their own shared routes by 0.7. Logged-out viewers get rating, popularity and (with `lat`/`lng`) nearby only.

## Rate a Run

```
PATCH /api/v1/runs/<run_id>/
```

Login required; only the runner. Body `{"rating": 1-5}`. Returns `{"id", "rating"}`. The rating is private and only used for recommendations.

---

# Free Runs

`POST /api/v1/runs/` also accepts a free run without a route. Send exactly one of `route_id`, `temporary_route_id` or `path`.

```json
{
    "path": [[127.0, 37.5], [127.0005, 37.5004]],
    "distance_m": 3050,
    "duration_s": 1100,
    "start_name": "Han river",
    "splits": [360, 370, 365]
}
```

`path` is the recorded trail as `[longitude, latitude]` points (2 to 20000). The server simplifies it (5 m tolerance) and, for paths of 1 km or more, removes the first and last 200 m so the runner's home isn't exposed. It is saved as a new route owned by the runner with `source: "free"`, so it can be saved, shared, reviewed and run again like any other route. `distance_m` stays the distance the runner actually ran.

Run history items include `source` (`generated` or `free`).

---

# Challenges

## Summary

```
GET /api/v1/challenges/?tz=Asia/Seoul
```

Login required. `tz` is the phone's IANA time zone (default `Asia/Seoul`); weeks (Sunday to Saturday), months and streaks are counted in it.

Returns:

* `goals`: `weekly_goal_m`, `monthly_goal_m` (0 means no goal), `week_m`, `month_m`, `week_start`, `month_start`
* `streak`: `current` (consecutive days ending today or yesterday) and `best`
* `totals`: `runs`, `distance_m`
* `personal_bests`: `longest_run_m`, `fastest_pace_s` (runs of 1 km or more), `fastest_1k_s`, `fastest_5k_s` (best five consecutive km splits), `best_week_m`; each `{"value", "date"}` or null. Empty when there are no runs.
* `badges`: 25 lifetime quests (shown as a checklist; finishing one earns its badge), each with `id`, `title`, `description` (request language), `earned`, `earned_at`, `progress`, `target`. Distance badges use meters for `progress` and `target`.

## Goals

```
PUT /api/v1/challenges/goals/
```

Body: `{"weekly_goal_m": 20000, "monthly_goal_m": 80000}`. Either key may be left out. Values are 0 to 1,000,000.
