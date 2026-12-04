# RunTime

RunTime helps runners plan a route and pace, follow pedestrian directions, track a run, and review an AI-generated report. It uses TMAP pedestrian routing and Gemini-powered planning and coaching.

## Features

- **Pedestrian route generation:** Create loop, out-and-back, and point-to-point routes using TMAP pedestrian directions. Route requests below 0.5 km are rejected. Generated route options can be regenerated.
- **Route preferences:** Select preferences such as flatter routes, hill training, fewer signalized crossings, or distance accuracy. Add a written request for route and workout planning.
- **Route information and briefing:** Review route distance, elevation gain, signalized crossing information where available, and a short AI-generated pre-run briefing.
- **Pace planning:** Set an optional pace range and alert preferences. Request different pace targets for sections of the run, then review and edit the generated plan.
- **Run navigation and tracking:** Follow turn-by-turn voice directions while the app tracks GPS location, route progress, distance, elapsed time, speed, and pace. Includes automatic pause/resume and pace alerts when configured.
- **Kilometer updates and AI coaching:** Hear a short tone and the rule-based split summary at each kilometer. The app can then request a short AI coaching cue for the next section. AI coaching is asynchronous and does not block normal run guidance.
- **Run reports:** Review run statistics, split pace, charts, and an AI-generated post-run report. Sign in to save runs and access account-based features.
- **Place search:** Search for start and end points using TMAP POI search. When configured, Google Places is used for English place search and reverse geocoding; otherwise the backend falls back to TMAP and Gemini translation.
- **Saved routes and community:** Save and manage routes, share route links, review community routes, create posts, and organize group runs.
- **Korean and English:** Change the app language from the login screen or My Page.
- **Optional telemetry:** If a user opts in, the app sends limited feature-usage, response-time, and app-health events for aggregate product evaluation.

## Project Structure

- `android_app/`: Android app built with Kotlin and Jetpack Compose
- `backend/`: Django REST API and route/AI services
- [Backend API schema](backend/api_schema.md)

## Requirements

- Android Studio with Android SDK Platform 37 installed to build the current app
- JDK 17 for the current Android Gradle Plugin ([AGP 9.3 release notes](https://developer.android.com/build/releases/agp-9-3-0-release-notes)); the Gradle wrapper downloads the configured Gradle version
- Android 13 (API 33) or later on a device or emulator
- Python 3.12 or later for the backend
- A TMAP app key and Google AI Studio API key for the core route and AI features

## API Keys and Configuration

Never commit API keys, OAuth credentials, Firebase service-account files, or `.env` files.

### Backend environment variables

Copy `backend/.env.example` to `backend/.env` and configure:

- `TMAP_APP_KEY`: Required for TMAP POI search and pedestrian route guidance.
- `GOOGLE_API_KEY`: Required for Gemini-powered pace planning, route briefing, live coaching, and run reports.
- `GEMINI_MODEL`: Optional model override. The code defaults to `gemini-3.1-flash-lite`.
- `GOOGLE_CLIENT_ID`: Required for Google sign-in verification by the backend.
- `GOOGLE_PLACES_API_KEY`: Optional Google Places API (New) key. Used for English place search and reverse geocoding. If unset or unavailable, the backend uses TMAP results and Gemini translation for English requests.
- `FIREBASE_CREDENTIALS`: Optional path to a Firebase service-account JSON file for push notifications.

For Render, add backend secrets as service environment variables using the same names. Do not put secret values in the repository or this README.

### Android user-level Gradle properties

Add these to the user-level Gradle properties file, not to a committed project file:

```properties
NAVER_MAP_CLIENT_ID=your_naver_cloud_maps_client_id
GOOGLE_WEB_CLIENT_ID=your_google_web_oauth_client_id
```

On Windows, this is usually `%USERPROFILE%\.gradle\gradle.properties`. On macOS/Linux, it is usually `~/.gradle/gradle.properties`.

If push notifications are enabled, also add the following Firebase values from the Android app's Firebase configuration:

```properties
FIREBASE_PROJECT_ID=your_project_id
FIREBASE_APP_ID=your_firebase_app_id
FIREBASE_API_KEY=your_firebase_api_key
FIREBASE_SENDER_ID=your_sender_id
```

The Firebase service-account JSON path belongs in backend `FIREBASE_CREDENTIALS`; keep that file outside the repository.

## Backend Setup

From the repository root, create and activate a virtual environment:

```bash
cd backend
python -m venv .venv
```

Activate it:

```bash
# macOS or Linux
source .venv/bin/activate

# Windows PowerShell
.venv\Scripts\Activate.ps1
```

Install dependencies and create the local environment file:

```bash
pip install -r requirements.txt
```

```bash
# macOS or Linux
cp .env.example .env

# Windows PowerShell
Copy-Item .env.example .env
```

Set the required keys in `backend/.env`, then run migrations and start Django:

```bash
python manage.py migrate
python manage.py runserver
```

Run the backend test suite with:

```bash
python manage.py test api
```

## Android Setup

1. Add `NAVER_MAP_CLIENT_ID` and `GOOGLE_WEB_CLIENT_ID` to the user-level Gradle properties file.
2. Open `android_app/` in Android Studio, install the required Android SDK, and sync Gradle.
3. Start the backend locally. The default emulator URL, `http://10.0.2.2:8000/`, points to the host computer.
4. For a physical device, connect the phone and computer to the same network, allow the backend port through the computer firewall, and build with the computer's reachable LAN address:

```powershell
cd android_app
.\gradlew.bat assembleDebug "-PRUNTIME_BASE_URL=http://<computer-ip>:8000/"
```

For an Android emulator, build with the default URL:

```powershell
cd android_app
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
```

The debug APK is generated at `android_app/app/build/outputs/apk/debug/app-debug.apk`.

## Push Notifications (Optional)

Without Firebase configuration, the app remains usable, but push notifications are unavailable.

1. Create a Firebase project and register an Android app with package name `com.example.runtime`.
2. Put the service-account JSON outside the repository and set its path in backend `FIREBASE_CREDENTIALS`.
3. Add the Android Firebase values listed above to the user-level Gradle properties file.

## Demo Videos

- [Iteration 1 demo](iteration1_demo.mp4)
- [Iteration 3 demo](iteration3_demo.mp4)
- [Iteration 4 demo](iteration4_demo.mp4)
- [Iteration 5 demo](docs/demo/iteration5_demo.mp4)
