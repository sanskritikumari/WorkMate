# WorkMate: Employee Self-Service for Android

WorkMate is an employee self-service app for a large services company. Employees **check in with location verification**, **apply for leave**, and **follow company announcements**. Managers **approve leave** and **see who is working today**. The app is **offline-first**: you can check in or apply for leave with no network, and your changes sync automatically and safely when the connection returns.

> Final project for the Wipro mobile (Android) training programme.

| | |
|---|---|
| **Platform** | Android 8.0+ (minSdk 26, targetSdk 34) |
| **Language / UI** | Kotlin, Jetpack Compose, Material 3 (light and dark) |
| **Architecture** | MVVM with a repository layer, unidirectional data flow, Hilt DI |
| **Data** | Room (offline cache and outbox), DataStore, Retrofit + OkHttp + kotlinx.serialization |
| **Background** | WorkManager (sync with exponential backoff, daily check-in reminder) |
| **Security** | Android Keystore AES-GCM token encryption, biometric app lock, no cloud backup of HR data |
| **Tests** | 102 JVM tests (rules, server, Robolectric integration, ViewModels, workers) and 7 Compose UI tests on an emulator, all run in CI. 90.6% line coverage of the logic layers |

**Try it:** download `app-mock-release.apk` from the [latest release](../../releases/tag/latest). This demo build contains a simulated server, so it works on any phone with no setup.

| Demo account | Role | Password |
|---|---|---|
| `E1001` Asha Verma | Employee | `demo123` |
| `E1002` Rahul Mehta | Employee | `demo123` |
| `M2001` Priya Nair | Manager (Asha, Rahul and Kiran report to her) | `demo123` |

## Screenshots

Captured automatically by the emulator UI tests in CI (demo build, Android 10).

| Sign in | Employee home | Checked in | Remote check-in |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/01_login.png" width="200"> | <img src="docs/screenshots/02_home_employee.png" width="200"> | <img src="docs/screenshots/03_checked_in.png" width="200"> | <img src="docs/screenshots/04_remote_note.png" width="200"> |
| **Apply leave** | **Waiting to sync (offline)** | **Attendance history** | **Manager home** |
| <img src="docs/screenshots/05_apply_leave.png" width="200"> | <img src="docs/screenshots/06_leave_pending_sync.png" width="200"> | <img src="docs/screenshots/07_attendance.png" width="200"> | <img src="docs/screenshots/08_home_manager.png" width="200"> |
| **Approvals** | **Team today** | | |
| <img src="docs/screenshots/09_approvals.png" width="200"> | <img src="docs/screenshots/10_team_today.png" width="200"> | | |

---

## Features

### Employee
- **Geofenced check-in and check-out.** The app compares your position with the office location (haversine distance, 200 m radius). Inside the radius you're recorded as *Office* with your distance; outside it you're recorded as *Remote*, and you must add a short note for your manager. If no location is available you can still check in as remote. Location permission is requested only when you tap **Check in**.
- **Today card** with a live hours-worked counter, and a holiday or weekend notice.
- **Attendance history** month by month, with present / office / remote / late / on-leave / absent counts and average day length. Weekends and public holidays are recognised.
- **Leave:** Casual, Sick and Earned leave with **live balances** (entitlement − approved − pending). The form validates company policy as you type:
  - only working days are counted (weekends and holidays are skipped); half days are supported;
  - casual leave: at most 3 working days per request and never in the past;
  - sick leave: can be backdated up to 7 days;
  - earned leave: needs 3 days' notice;
  - no overlap with another pending or approved request, and no going over your balance.
- **Cancel** a pending request or a future approved one. A request that never reached the server is simply withdrawn.
- **Announcements** with pinned items and read/unread state.
- **Notifications** when your manager approves or rejects a request, and a **9:45 reminder** on working days if you haven't checked in (skipped on holidays and leave days).

### Manager
- **Approvals inbox:** approve with one tap, or reject with a reason (required). There's a badge on the Team tab and a card on Home.
- **Team today:** who is in the office, remote, on leave, or not checked in yet.
- Approvals are **online-only** by design, so a manager always decides on the latest version of a request.

### Everyone
- **Works offline.** Changes are saved on the phone first and shown as *Waiting to sync*. They're sent when the network returns, with retries by WorkManager.
- **Biometric app lock** (fingerprint, face or screen lock). The app locks on start and after 30 s in the background.
- Light, dark or system theme. Accessibility: content descriptions, headings, merged list items and live-region error messages.
- **Demo controls** (demo build only) on the Profile screen: *I'm at the office* on/off, *Simulate no network*, and *Reset demo data*. These let you show geofencing and offline sync at a desk.

---

## Architecture

```mermaid
flowchart LR
  subgraph UI["UI layer (Jetpack Compose)"]
    S[Screens] -->|events| VM[ViewModels]
    VM -->|StateFlow&lt;UiState&gt;| S
  end
  subgraph Data["Data layer"]
    R[Repositories<br/>Auth · Attendance · Leave · Team · Announcements]
    SC[SyncCoordinator<br/>push outbox, then pull]
  end
  subgraph Core["Core"]
    RULES[Business rules<br/>LeaveRules · AttendanceRules<br/>pure Kotlin]
    DB[(Room<br/>cache + outbox)]
    DS[(DataStore<br/>encrypted session)]
    API[Retrofit API<br/>+ AuthInterceptor]
    LOC[LocationProvider]
    WM[WorkManager<br/>SyncWorker · ReminderWorker]
  end
  VM --> R
  VM --> SC
  R --> RULES
  R --> DB
  R --> API
  R --> DS
  R --> LOC
  SC --> R
  WM --> SC
  API -->|mock flavor| MOCK[MockBackend<br/>in-app demo server]
  API -->|live flavor| SRV[(REST server)]
```

**Packages** (`app/src/main/java/com/workmate/app`):

| Package | Responsibility |
|---|---|
| `core/model` | Domain models: `User`, `AttendanceRecord`, `LeaveRequest`, `LeaveBalance`, `OfficeConfig`… |
| `core/rules` | **All business rules, as pure functions** (no Android). The app and the demo server use the same code. |
| `core/network` | API contract (`WorkMateApi`), DTOs, mappers, error mapping (`AppError`), auth interceptor |
| `core/database` | Room entities and DAOs, including merge logic that never overwrites unsynced local changes |
| `core/security` | Keystore cipher, session store, app lock |
| `core/work` | WorkManager workers and scheduling |
| `data` | Repositories and `SyncCoordinator` |
| `ui/*` | One package per feature: screen + ViewModel |
| `src/mock` | Demo flavor: `MockBackend`, `MockInterceptor`, simulated location |
| `src/live` | Live flavor: real device location, real server URL |

### Build flavors

| Flavor | Application ID | Server | Location |
|---|---|---|---|
| `mock` | `com.workmate.app.demo` | `MockBackend` inside the app (the request still goes through Retrofit, OkHttp and the auth interceptor, so the real client stack runs) | Simulated (office / home) |
| `live` | `com.workmate.app` | `BuildConfig.BASE_URL` | Platform `LocationManager` (no Play services needed) |

Release builds are minified and resource-shrunk with R8 (`proguard-rules.pro` keeps the serializers).

---

## How offline sync works

1. **Write locally first.** A check-in or leave request is stored in Room with a sync state (`PENDING`) and, for leave, a *pending action* (`CREATE` or `CANCEL`). This is the outbox. The UI shows it immediately.
2. **Push, then pull.** `SyncCoordinator` (guarded by a mutex, so the screen and the background worker never sync at the same time) sends the outbox, then fetches fresh data.
3. **Safe retries.**
   - Attendance is sent with an idempotent `PUT /attendance/{date}`.
   - A leave request's ID is a UUID created on the phone, and the server treats a repeated `POST` with the same ID as the same request.
   - So a retry after a lost response can never create a duplicate.
4. **Conflicts: the server wins, and the user is told.**
   - If you cancel offline while your manager rejects the request, the server answers `409`. The local change is dropped, the real status is shown, and you get a notification.
   - If the server refuses a request with `422` (for example, the same day was booked from another device), the request stays visible as *Not synced*, with **Try again** and **Remove**.
5. **Merging never loses work.** Pulled data replaces local rows *except* those that still have unsent changes.
6. **When offline,** `SyncWorker` is queued with a *network connected* constraint and exponential backoff (30 s base, up to 8 attempts). There is also an hourly periodic sync.
7. **Session expiry:** a `401` signs the user out and clears local HR data.

---

## Testing

All tests run in GitHub Actions on every push (see [`.github/workflows/ci.yml`](.github/workflows/ci.yml)). Results, the coverage report and emulator screenshots are pushed to the [`results`](../../tree/results) branch.

| Suite | Where | What it proves |
|---|---|---|
| **Business rules** (33) | `src/test` | Working-day counting with weekends, holidays and half days; each leave policy; overlap; balances; haversine distance; geofence; lateness with grace; hours worked; month summary; reminder rules; error mapping; formatting |
| **Demo server** (13) | `src/testMock/mock` | Auth and 401s; role checks (403); idempotent create; the server enforcing the same rules (422); decide-once (409); cancel conflicts; attendance validation; persistence across restarts |
| **Integration** (12) | `src/testMock/integration` | The **real app graph** (Hilt, Retrofit, OkHttp, Room DAOs, repositories, sync) running under Robolectric: offline apply → sync → manager approves → one notification; offline check-in/out → one server record; cancel-vs-reject conflict; server refusal kept as failed; session expiry; background retry scheduled |
| **ViewModels and workers** (11) | `src/testMock/integration` | Login, remote check-in dialog flow, dashboard state, live leave-form validation, cancel offline, reminder worker, sync worker retry/give-up |
| **Compose UI** (7) | `src/androidTestMock` | Full journeys on an Android emulator, with screenshots: login errors, office and remote check-in, offline leave application syncing when back online, attendance history, manager approve/reject, role-based tabs |

**Coverage** (JaCoCo, JVM tests, logic layers; UI code is covered by the emulator tests instead):

| Layer | Lines | Branches |
|---|---|---|
| `core/rules` (business rules) | 100% | 96.4% |
| `core/work` (workers, scheduling) | 98.1% | 88.9% |
| `core/database` (DAOs, merge logic) | 97.6% | 85.0% |
| `data` (repositories, sync) | 92.7% | 66.0% |
| `core/network` (API, errors, mappers) | 89.1% | 78.4% |
| `mock` (demo server) | 99.2% | 77.1% |
| `core/security` | 49.5% | 44.6% (the Keystore cipher and lifecycle lock need a real device) |
| **Total** | **90.6%** | **75.2%** |

Run locally:

```bash
./gradlew testMockDebugUnitTest testLiveDebugUnitTest      # JVM tests
./gradlew connectedMockDebugAndroidTest                    # UI tests (device or emulator)
./gradlew assembleMockRelease                              # installable demo APK
```

---

## REST API (implemented by the demo server)

| Method | Path | Notes |
|---|---|---|
| `POST` | `/auth/login` | `{employeeId, password}` → `{token, user}` |
| `GET` | `/me`, `/config` | Profile; office location, radius, workday start, grace minutes, holidays |
| `PUT` | `/attendance/{date}` | Idempotent upsert of one day |
| `GET` | `/attendance?month=yyyy-MM` | |
| `GET` | `/leave/balances`, `/leave/requests` | |
| `POST` | `/leave/requests` | Idempotent by client-generated `id`; `422` on rule violations |
| `POST` | `/leave/requests/{id}/cancel` | `409` if already decided or started |
| `GET` | `/team/requests?status=PENDING` | Manager only (`403` otherwise) |
| `POST` | `/team/requests/{id}/decision` | `{approve, comment}`; `409` if already decided; reason required to reject |
| `GET` | `/team/today`, `/announcements` | |

Errors are returned as `{code, message}` and shown to the user as-is.

---

## Security and privacy

- The session token is encrypted with **AES-256-GCM** using a key in the **Android Keystore**, then stored in DataStore.
- `allowBackup="false"` and data-extraction rules exclude all app data from cloud backup and device transfer.
- The `Authorization` header is redacted from debug HTTP logs; there's no logging in release builds.
- Optional **biometric / device-credential app lock**.
- Signing out (or a `401`) wipes the local database. A warning is shown first if there are unsynced changes.
- Only the permissions that are needed, each requested in context. Location and fingerprint are declared `required="false"`, so phones without GPS or a fingerprint sensor can still install the app.
