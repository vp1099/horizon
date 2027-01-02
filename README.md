# Horizon — Daily Life Planner

**Horizon** is an Android daily life planner built with Kotlin and Jetpack Compose that helps you organize tasks across five time horizons—**Daily**, **Weekly (Sat/Sun)**, **Monthly**, **Long Term**, and **Vision (Long-Long Term)**—with cloud sync, AI text-to-task parsing, scheduled push notification reminders, recurring cycle history, and visual analytics.

---

## Features

- **Five Life Horizons**
  - **Daily** — everyday habits and routines (`repeat` supported).
  - **Weekly (Sat/Sun)** — weekend resets, errands, and weekly plans (`repeat` supported).
  - **Monthly** — bills, reviews, and monthly commitments (`repeat` supported).
  - **Long Term** — quarterly to 1-year milestones.
  - **Vision (Long-Long Term)** — multi-year life goals.
- **Clean Dashboard (`Today's focus`)**
  - Animated circular progress hero card with completion percentage and Pending / Missed / Deferred counts.
  - Quick callout card to launch **Smart Sort**.
  - Horizontal **Life horizons** summary strip (tap any horizon card to filter the Planner).
  - **Today's focus** uses `PlannerTask.isInTodayFocus(...)` to show active Daily, Weekend, and Monthly tasks for the current period, plus collapsible **Long Term** and **Vision** expandable panels right below so big-picture goals stay accessible without cluttering today's list.
- **Flexible Task Scheduling & Recurrence**
  - **One-time scheduled tasks:** Setting a specific date and time on a new task defaults to one-time mode—it appears **only** on that exact date and does not leak onto other days.
  - **Monthly task visibility:**
    - Unscheduled monthly tasks (repeating or non-repeating) stay active throughout the entire month instead of appearing only on day 1.
    - Repeating monthly tasks remain visible in **Today's focus** every day of the month (respecting any optional date range or weekday filter), while calendar day views place scheduled repeating monthly tasks on their due day (automatically clamped for shorter months such as February).
    - One-time monthly tasks with a specific date and time still appear **only** on that exact scheduled date.
  - **Recurring tasks with date ranges:** Toggle **Repeat automatically** on Daily, Weekly (Sat/Sun), or Monthly tasks to configure:
    - Optional inclusive **From / To date range** (`repeatStartDateKey`, `repeatEndDateKey`).
    - Optional **Active days of the week** (Mon–Sun pills, `repeatDaysCsv`).
  - **Automatic cycle rollover:** When a new day, week (Monday-start), or month begins, completed/pending recurring tasks log the previous cycle into history and reset to `Pending` with the reminder time preserved. Tasks stop resetting once past their end date.
- **Planner Views (`List | Day | Week | Month`)**
  - **List** view with horizon and status filter chips.
  - **Day**, **Week**, and **Month** calendar views powered by `PlannerTask.isActiveOnDate(...)` so calendar dots and task lists strictly match each task's scheduled date, recurrence range, and selected weekdays (including full-month visibility for unscheduled monthly goals and clamped end-of-month due dates).
  - Tap past or future cycles to view or update historical outcomes stored in `taskLogs`.
- **Smart Sort (AI Text-to-Task Segregation)**
  - Paste free-form notes, messages, or a brain dump and Horizon automatically extracts actionable tasks, assigns horizons/priorities, and suggests dates and times using **Firebase AI Logic** (`gemini-4-hydrogen` with `gemini-3.5-flash-lite` fallback and structured JSON schema output).
  - Review, edit horizon/time, toggle **Once / Repeats**, toggle reminder notifications, and batch-save selected drafts to Firestore.
- **Local Push Notifications**
  - Schedule exact reminder notifications at a task's chosen date and time using `AlarmManager`.
  - Automatically reschedules active reminders across device restarts via `TaskBootReceiver`.
  - Includes a **Send test notification** option in the Dashboard profile menu.
- **Status Tracking & Analytics**
  - Mark any task as **Pending**, **Complete**, **Not Complete**, or **Deferred** from the task card quick bar, overflow menu, or editor sheet.
  - Canvas-rendered analytics charts:
    - KPI grid: **Completion Rate**, **Active Streak**, **Reminders Set**, and **Auto-Repeating** (with logged cycle count).
    - **Status distribution** donut chart.
    - **Last 7 days** trend bar chart (merges live completions and historical cycle logs).
    - **Horizon breakdown** progress bars.
- **Adaptive Layout**
  - Uses a bottom `NavigationBar` on compact screens (phones) and switches to a side `NavigationRail` on expanded screens (tablets/foldables `>= 600.dp`).
  - Edge-to-edge layout with safe drawing insets and minimum `48.dp` interactive touch targets.

---

## Tech Stack

| Layer | Technology |
| --- | --- |
| Language | Kotlin |
| UI Framework | Jetpack Compose + Material Design 3 |
| Navigation | Navigation Compose (`dashboard`, `tasks`, `smart_paste`, `analytics`) |
| Architecture | MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`) |
| Authentication | Firebase Auth with Google Sign-In via Jetpack `CredentialManager` |
| Cloud Database | Firebase Firestore (named database) |
| AI / Smart Sort | Firebase AI Logic (`Firebase.ai` with structured JSON output) |
| Security / Attestation | Firebase App Check |
| Notifications | Android `AlarmManager` + `BroadcastReceiver` + notification channel |
| Image Loading | Coil (`coil-compose`) |
| Typography | Bundled **Fraunces** (display) & **Plus Jakarta Sans** (UI) in `res/font/` |
| Testing | JUnit, Robolectric, Firebase Firestore Emulator (`firestore.test.js`) |

---

## Project Configuration

- **App Name:** Horizon
- **Application ID:** `com.aistudio.horizon.kqvxzm`
- **Namespace:** `com.example`
- **SDK Versions:** `minSdk = 24`, `compileSdk = 37`, `targetSdk = 37`
- **Java Compatibility:** Java 11
- **Firebase Project / Database Config:** Defined in `app/google-services.json`, `app/src/main/res/values/firebase_applet_config.xml`, and `firebase.json`.
  - Database ID: `ai-studio-android-horizon-87e28f76-f9df-46aa-ba21-a0aeb8de1649`

> **Note on API Keys:** Horizon uses Firebase AI Logic (`Firebase.ai`) and App Check for Smart Sort, so no Gemini API key needs to be hardcoded in source code or `local.properties`.

---

## Project Structure

```text
.
├── app/
│   ├── build.gradle.kts                  # App dependencies, SDK, signing, and plugins
│   ├── google-services.json              # Firebase Android app configuration
│   └── src/main/
│       ├── AndroidManifest.xml           # Permissions, MainActivity, and alarm/boot receivers
│       ├── java/com/example/
│       │   ├── MainActivity.kt           # Entry point, App Check init, Auth gate, NavHost
│       │   ├── auth/
│       │   │   └── AuthHelpers.kt        # Google Sign-In via Credential Manager & sign-out
│       │   ├── core/
│       │   │   └── AppCheckInit.kt       # Firebase App Check setup
│       │   ├── data/
│       │   │   ├── FirestoreErrorHandler.kt
│       │   │   ├── PlannerModels.kt      # Enums, PlannerTask (isActiveOnDate, isInTodayFocus), TaskCycleLog, drafts
│       │   │   ├── SmartPasteParser.kt   # Firebase AI Logic structured parser + fallback
│       │   │   └── TaskRepository.kt     # Firestore CRUD, batch save, rollover, cycle logs
│       │   ├── notifications/
│       │   │   ├── TaskBootReceiver.kt   # Reschedules reminders after device reboot
│       │   │   ├── TaskReminderReceiver.kt
│       │   │   └── TaskReminderScheduler.kt
│       │   ├── ui/
│       │   │   ├── components/
│       │   │   │   ├── PeriodCalendarComponents.kt # Day/Week/Month filters, strips, grids
│       │   │   │   ├── TaskCard.kt       # Task display, status pills, range/repeat badges
│       │   │   │   └── TaskEditorSheet.kt # Create/edit modal with date range & weekday pickers
│       │   │   ├── screens/
│       │   │   │   ├── AnalyticsScreen.kt
│       │   │   │   ├── AuthScreen.kt
│       │   │   │   ├── DashboardScreen.kt # Hero card, horizons, Today's focus & goal panels
│       │   │   │   ├── SmartPasteScreen.kt
│       │   │   │   └── TasksScreen.kt
│       │   │   └── theme/
│       │   │       ├── Color.kt
│       │   │       ├── Theme.kt
│       │   │       └── Type.kt
│       │   ├── util/
│       │   │   └── DateTimeUtils.kt      # Calendar, cycle keys, weekday CSV, range formatting, month-day clamping
│       │   └── viewmodel/
│       │       └── PlannerViewModel.kt   # Streams, rollover checks, CRUD, analytics aggregation
│       └── res/
│           ├── drawable/                 # Generated illustrations & adaptive/notification icons
│           ├── font/                     # fraunces.ttf, plus_jakarta_sans.ttf
│           └── values/                   # strings.xml, colors.xml, themes.xml, Firebase config
├── firebase-blueprint.json               # Firestore schema blueprint
├── firebase.json                         # Firestore database & emulator config
├── firestore.rules                       # Zero-trust per-user security & validation rules
├── firestore.test.js                     # Firestore rules unit tests
├── build.gradle.kts                      # Root Gradle plugins
├── settings.gradle.kts                   # Project settings (rootProject.name = "Horizon")
└── metadata.json                         # Platform metadata
```

---

## Firestore Data Model & Security Rules

All data is strictly isolated per authenticated user under `/users/{userId}` with schema validation enforced in `firestore.rules`.

### `/users/{userId}/tasks/{taskId}` (`PlannerTask`)

| Field | Type | Description |
| --- | --- | --- |
| `userId` | `string` | Owner's Firebase Auth UID (immutable). |
| `title` | `string` | Task title (1–160 chars). |
| `notes` | `string?` | Optional details (0–1000 chars). |
| `horizon` | `enum` | `DAILY`, `WEEKLY_WEEKEND`, `MONTHLY`, `LONG_TERM`, `LONG_LONG_TERM`. |
| `status` | `enum` | `PENDING`, `COMPLETED`, `NOT_COMPLETED`, `DEFERRED`. |
| `priority` | `enum` | `LOW`, `MEDIUM`, `HIGH`. |
| `scheduledAtMillis` | `integer?` | Optional due date & reminder timestamp (epoch ms). |
| `reminderEnabled` | `boolean` | Enables local push notification at `scheduledAtMillis`. |
| `repeatEnabled` | `boolean` | Enables automatic cycle reset/rollover (daily/weekly/monthly only). |
| `repeatStartDateKey` | `string?` | Optional inclusive start date (`yyyy-MM-dd`). |
| `repeatEndDateKey` | `string?` | Optional inclusive end date (`yyyy-MM-dd`). |
| `repeatDaysCsv` | `string?` | Optional comma-separated ISO weekdays (`1`=Mon .. `7`=Sun). |
| `currentCycleKey` | `string?` | Active cycle ID (`yyyy-MM-dd`, `yyyy-Www`, or `yyyy-MM`). |
| `completedAtMillis` | `integer?` | Epoch ms when marked `COMPLETED`. |
| `source` | `enum` | `MANUAL` or `AI_PASTED` (immutable). |
| `createdAt` | `timestamp` | Server timestamp at creation (immutable). |
| `updatedAt` | `timestamp` | Server timestamp on every write (`<= request.time`). |

### `/users/{userId}/taskLogs/{logId}` (`TaskCycleLog`)

Stores historical snapshots for each task and cycle (`{taskId}_{cycleKey}`):
- `userId`, `taskId`, `title`, `horizon`, `cycleKey`, `dateKey` (`yyyy-MM-dd`), `status`, `recordedAtMillis`, `createdAt`, `updatedAt`.

---

## Permissions

Declared in `app/src/main/AndroidManifest.xml`:
- `INTERNET` — Firestore sync, Google Sign-In, and Firebase AI Logic.
- `POST_NOTIFICATIONS` — Requested at runtime on Android 13+ (API 33+) for task reminders.
- `SCHEDULE_EXACT_ALARM` — Exact delivery of scheduled task reminder notifications.
- `RECEIVE_BOOT_COMPLETED` — Restores scheduled reminder alarms after device restart.
- `VIBRATE` — Notification vibration feedback.

---

## Build & Testing

### Build Debug APK
```bash
./gradlew :app:assembleDebug
```

### Run Local Unit & Robolectric Tests
```bash
./gradlew :app:testDebugUnitTest
```

### Run Firestore Security Rules Tests
With the local Firestore emulator running on `127.0.0.1:8085` (configured in `firebase.json`):
```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

---

## Design System

- **Theme:** Editorial Dawn (Material Design 3)
- **Typography:** Fraunces (editorial serif headings) paired with Plus Jakarta Sans (clean body/UI copy)
- **Color Coding:** Distinct accent colors for each life horizon and task status across task cards, calendar dots, chips, and analytics charts.
