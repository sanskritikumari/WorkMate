# WorkMate: Employee Self-Service (Android + Spring Boot)

[![WorkMate CI](https://github.com/sanskritikumari/WorkMate/actions/workflows/ci.yml/badge.svg)](https://github.com/sanskritikumari/WorkMate/actions/workflows/ci.yml)

WorkMate is an employee self-service system for a large services company. It has two parts:

- **An Android app**, offline-first, in English and Hindi, for phones and tablets.
  - Employees check in with location verification, apply for leave, correct missed attendance and claim expenses (the receipt is read on the phone).
  - Employees can also browse the company directory and team calendar, and use a home-screen check-in widget.
  - Managers approve all of these requests from one inbox and see who is working today.
- **A Spring Boot server** (Kotlin, PostgreSQL, JWT) that runs **the same business rules as the app**: both are built from one shared Kotlin module.

> Final project by **Sanskriti Kumari** for the Wipro mobile (Android) training programme.

**Submission documents** (in [`docs/submission`](docs/submission)):

| Document | PDF | Editable |
|---|---|---|
| Project report (10 pages) | [WorkMate Project Report.pdf](docs/submission/WorkMate%20Project%20Report.pdf) | [Word (.docx)](docs/submission/WorkMate%20Project%20Report.docx) |
| Presentation (12 slides, with speaker notes) | [WorkMate Presentation.pdf](docs/submission/WorkMate%20Presentation.pdf) | [PowerPoint (.pptx)](docs/submission/WorkMate%20Presentation.pptx) |

<p align="center"><img src="docs/demo/workmate-demo.gif" width="300" alt="WorkMate demo"><br>
<a href="docs/demo/workmate-demo.mp4">Full demo video (1.5 min)</a>: recorded automatically on an emulator by CI</p>

**Try it:** install `app-mock-release.apk` from the [latest release](../../releases/tag/latest). This demo build contains the server logic itself, so it runs on any phone with no setup.

| Demo account | Role | Password |
|---|---|---|
| `E1001` Asha Verma | Employee | `demo123` |
| `E1002` Rahul Mehta | Employee | `demo123` |
| `M2001` Priya Nair | Manager of Asha, Rahul and Kiran | `demo123` |

The Profile screen of the demo build has switches for *I'm at the office* and *Simulate no network*, so geofencing and offline sync can be shown at a desk.

| | |
|---|---|
| **App** | Kotlin, Jetpack Compose, Material 3, MVVM, Hilt, Room, DataStore, WorkManager, Retrofit/OkHttp, Glance, ML Kit; minSdk 26, targetSdk 34 |
| **Server** | Kotlin, Spring Boot 3.3, Spring Security (JWT resource server), Spring Data JPA, Flyway, PostgreSQL 16, Docker |
| **Shared** | Pure Kotlin module: domain models, business rules, JSON wire format, the server's request handling |
| **Quality** | 145 JVM test runs, 10 server and contract tests, 13 emulator UI tests (one against the real server), screenshot tests with an accessibility audit, Detekt + ktlint, Baseline Profile + Macrobenchmark, Dependabot. All run in CI. |

---

## Screenshots

Rendered by the screenshot tests in CI from the real app with demo data. The Hindi, dark and tablet versions come from the same tests.

| Sign in | Employee home | Attendance | Leave |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/01_login.png" width="190"> | <img src="docs/screenshots/02_home.png" width="190"> | <img src="docs/screenshots/03_attendance.png" width="190"> | <img src="docs/screenshots/04_leave.png" width="190"> |
| **New expense claim** | **Manager home** | **Approvals inbox** | **Team today** |
| <img src="docs/screenshots/05_new_expense.png" width="190"> | <img src="docs/screenshots/06_home_manager.png" width="190"> | <img src="docs/screenshots/07_approvals.png" width="190"> | <img src="docs/screenshots/08_team_today.png" width="190"> |
| **Team calendar** | **Dark theme** | **Hindi** | **Hindi: leave** |
| <img src="docs/screenshots/09_calendar.png" width="190"> | <img src="docs/screenshots/10_home_dark.png" width="190"> | <img src="docs/screenshots/11_home_hindi.png" width="190"> | <img src="docs/screenshots/12_leave_hindi.png" width="190"> |

**Tablet / foldable** (navigation rail, centred content):

<img src="docs/screenshots/14_tablet_approvals.png" width="640">

---

## Features

### Employees
- **Geofenced check-in and check-out.**
  - The app compares your position with the office (haversine distance, 200 m radius).
  - Inside the radius you're recorded as *Office*; outside it you're *Remote* and must add a note.
  - Location is asked for only when you tap **Check in**.
- **Attendance history** month by month: present, office, remote, late, on leave and absent counts, plus the average day length.
- **Attendance correction.** Missed days get a **Fix** button. You send the correct times and your manager approves them. Policy:
  - only the last 30 days, working days only, not while on approved leave;
  - check-out after check-in, at most 16 hours;
  - one pending correction per day.
- **Leave:** Casual, Sick and Earned, with live balances. Policy is checked as you type:
  - working days only, half days allowed;
  - casual: at most 3 days per request;
  - sick: can be backdated up to 7 days;
  - earned: needs 3 days' notice;
  - no overlap with other leave, and no going over your balance.
- **Expense claims.**
  - Snap or pick a receipt photo. **ML Kit reads the total on the phone, offline**, and fills in the amount (Indian number format: ₹1,23,456.50).
  - Each category has a limit, and a receipt is required above ₹500. Claims must be filed within 60 days.
  - Amounts are stored as whole paise, never as floating point.
- **Company directory** with offline search and one-tap call or email.
- **Calendar:** holidays, your leave, your attendance and teammates' leave in a month grid.
- **Home-screen widget:** today's status and a one-tap **Check in / Check out**. Away from the office, it opens the app at the note step.
- **Notifications** when a manager decides, and a 9:45 reminder on working days if you haven't checked in.

### Managers
- **One approvals inbox** for leave, attendance corrections and expense claims (with the receipt photo).
  - A reason is required to reject.
  - Decisions are online-only, so they are always made on the latest version of a request.
- **Team today:** who is in the office, remote, on leave or not in yet.

### Everyone
- **Works offline.** Every change is saved on the phone first and synced in the background (WorkManager, exponential backoff).
- **English and हिन्दी**, switchable in the app (per-app language, which Android 13+ also shows in system settings). Dates and "x min ago" follow the chosen language.
- **Phones, tablets and foldables:** bottom navigation on phones; a navigation rail and centred content on wide screens.
- Light, dark or system theme. Accessible: labels, headings, live regions, and switch rows that work as one control.
- **Biometric app lock**, encrypted token storage, and a rooted-device warning (live build).

---

## Architecture

```mermaid
flowchart TB
  subgraph Phone["Android app (:app)"]
    UI[Compose screens] --> VM[ViewModels]
    VM --> REPO[Repositories + SyncCoordinator]
    REPO --> ROOM[(Room<br/>cache + outbox)]
    REPO --> API[Retrofit + OkHttp<br/>auth + token refresh]
    WM[WorkManager] --> REPO
    WIDGET[Glance widget] --> REPO
  end
  subgraph Shared[":shared (pure Kotlin)"]
    RULES[Business rules<br/>leave, attendance, corrections, expenses]
    CORE["WorkMateService<br/>(server request handling)"]
    PORT{{WorkMateStore port}}
    CORE --> RULES
    CORE --> PORT
  end
  subgraph Server["Spring Boot server (:server)"]
    SEC[Spring Security JWT] --> CTRL[REST controllers] --> TX[Transactions] --> CORE
    JPA[JpaStore] -.implements.-> PORT
    JPA --> PG[(PostgreSQL<br/>Flyway)]
  end
  API -->|live build: HTTPS| SEC
  API -->|demo build: in-app| MOCK[MockBackend]
  MOCK --> CORE
  MEM[InMemoryStore] -.implements.-> PORT
  REPO --> RULES
```

**One rule book.** The leave, attendance, correction and expense policies live once, in `:shared`.

- The app uses the rules to validate forms instantly, even offline.
- The server uses the same code to enforce them.

**One request handler, two storage adapters (hexagonal design).**

- `WorkMateService` holds all server behaviour:
  - login with rotating refresh tokens;
  - role checks (403);
  - idempotent creates;
  - decide-once approvals (409);
  - rule violations (422).
- It talks to storage through the `WorkMateStore` interface:
  - the **Spring Boot server** implements it with **JPA/PostgreSQL**;
  - the **demo APK** implements it **in memory with a JSON file**.

  So the demo behaves exactly like production, and a contract test proves the app and the server agree.

| Module | What it contains |
|---|---|
| `:app` | Android app. Flavors: `mock` (demo with the in-app server) and `live` (real server) |
| `:shared` | Domain models, rules, DTOs, `WorkMateService`, `InMemoryStore`, demo data |
| `:server` | Spring Boot REST server: controllers, security, JPA entities, Flyway migrations |
| `:baselineprofile` | Baseline Profile generator and startup benchmarks |

---

## Offline sync, step by step

1. **Write locally first.** A check-in, leave request, correction or expense is saved in Room with a *pending action*. The UI shows it at once, marked *Waiting to sync*.
2. **Push, then pull.** `SyncCoordinator` (one at a time, guarded by a mutex) sends the outbox, then fetches fresh data.
3. **Safe retries.**
   - Attendance is an idempotent `PUT /attendance/{date}`.
   - Requests carry a phone-generated UUID, so a repeated `POST` is the same request.
   - The server stores times at millisecond precision, so a retry returns identical data.
4. **Conflicts: the server wins, and the user is told.**
   - Cancelling while the manager rejects returns `409`: the real status is shown and a notification explains why.
   - A request the server refuses (`422`) stays visible as *Not synced*, with **Try again** and **Remove**.
5. **Nothing unsent is ever overwritten** by pulled data.
6. **Tokens:**
   - Access tokens last 15 minutes. An expired one is renewed transparently with the refresh token and the request is retried (ten parallel 401s cause one refresh).
   - Refresh tokens rotate on every use. Replaying an old one revokes the whole session family.

---

## Server

```bash
# Quick start: in-memory H2 database, demo company loaded
./gradlew :server:bootRun --args='--spring.profiles.active=dev'

# Production-like: PostgreSQL + server in Docker
docker compose up --build

# Point the live app at it (the emulator reaches your computer at 10.0.2.2)
./gradlew installLiveDebug -Pworkmate.baseUrl=http://10.0.2.2:8080/
```

- **Deploy:** `render.yaml` is a one-click [Render](https://render.com) blueprint (free PostgreSQL plus the server, with a generated JWT secret).
- **Image:** CI also publishes the image `ghcr.io/sanskritikumari/workmate-server:latest` on every push.
- **Live app:** build it against a deployment with `-Pworkmate.baseUrl=https://<your-host>/`. Optionally add certificate pins with `-Pworkmate.certPins="host=sha256/...;host=sha256/..."`.

### REST API

| Method | Path | Notes |
|---|---|---|
| `POST` | `/auth/login`, `/auth/refresh`, `/auth/logout` | JWT access token (15 min) + rotating refresh token (30 days) |
| `GET` | `/me`, `/config`, `/announcements`, `/directory` | |
| `PUT` | `/attendance/{date}` | Idempotent upsert of one day |
| `GET` | `/attendance?month=yyyy-MM` | |
| `GET`, `POST` | `/attendance/regularizations` | Corrections; idempotent by client id; `422` on rule violations |
| `GET`, `POST` | `/leave/requests` (+ `GET /leave/balances`, `POST /leave/requests/{id}/cancel`) | Cancel returns `409` once decided or started |
| `GET`, `POST` | `/expenses` | The receipt is a base64 JPEG (≤ 300 KB) |
| `GET` | `/team/requests`, `/team/regularizations`, `/team/expenses` (`?status=PENDING`) | Manager only (`403`) |
| `POST` | `/team/{requests\|regularizations\|expenses}/{id}/decision` | `{approve, comment}`; `409` if already decided |
| `GET` | `/team/expenses/{id}/receipt`, `/team/today`, `/team/calendar?month=` | |

Errors always look like `{code, message}`. Two managers deciding the same request at the same moment are handled with optimistic locking: exactly one wins and the other gets `409` (this is tested).

---

## Testing

Everything below runs on every push in [GitHub Actions](.github/workflows/ci.yml). The results, coverage, screenshots, the demo video and the performance report are published to the [`results`](../../tree/results) branch.

| Suite | Tests | What it proves |
|---|---|---|
| Rules and server core (`:shared`) | 66 | Leave, attendance, correction and expense policy; Indian money formatting; receipt-total parsing on realistic OCR text; directory search; calendar grid; the server core (token rotation and reuse detection, role checks, receipt privacy, team-calendar scoping) |
| App (`:app`, JVM + Robolectric) | 64 | Token refresh against a real local HTTP server (10 parallel 401s → 1 refresh); certificate pinning over real TLS; root detection; the **real app graph** (Hilt, Retrofit, Room, sync) for every feature, offline and online, including conflicts; Room migration 1 → 2; ViewModels; workers; screenshot tests with an accessibility audit. The 12 flavor-independent tests also run for the live flavor (145 runs in total). |
| Server (`:server`) | 7 | Spring Security, JPA and Flyway on **PostgreSQL 16**: auth and expiry, refresh rotation, idempotency, 403/409/422, a **race between two simultaneous approvals**, receipts, corrections |
| Contract | 3 | The **app's own Retrofit interface** against the running Spring Boot server |
| Emulator UI | 12 + 1 | Compose journeys on Android 10: login, office and remote check-in, offline leave, fixing a missed day, expense claim, directory, calendar, Hindi, manager inbox. Plus the **live build against the real server** |

**Coverage of the logic layers** (JaCoCo, JVM tests): 81.8% of lines. Rules 100%, database 98.9%, workers 98.1%, repositories and sync 92.3%. The Spring server has 92.9% line coverage. The receipt OCR and the widget need a real device, so the emulator journeys cover them instead.

**Accessibility audit:** every screenshot test also checks that each visible tappable element has a label and a touch target of at least 48 dp. The audit found real problems that are now fixed:

- unlabeled switches, now whole-row toggles;
- a 43 dp button in Hindi, caused by the taller Devanagari text.

**Performance:**

- **Baseline Profile:** a profile of 25,325 rules is generated on an emulator and shipped in the app (`app/src/main/baseline-prof.txt`). Cold start is benchmarked with and without it on every push.
- **Emulator timings are noisy and only indicative.** CI emulators share CPUs and render in software. Three runs measured:

  | Run | Without profile (median) | With profile (median) |
  |---|---|---|
  | 1 | 681 ms | 631 ms |
  | 2 | 1100 ms | 1134 ms (no improvement) |
  | 3 | 785 ms | 757 ms |

  Measure on a real phone for real figures.
- **Debug builds** run LeakCanary and StrictMode (disk and network on the main thread, leaked closeables, cursors and activities).

**Static analysis:** Detekt with ktlint formatting rules (`config/detekt/detekt.yml`), zero issues allowed. Dependabot opens monthly dependency-update PRs.

---

## Security and privacy

- **Access tokens:** HS256 JWTs, validated on every request.
- **Refresh tokens:** opaque, rotated on every use; reuse detection revokes the whole session family.
- **On the phone:** both tokens are encrypted with **AES-256-GCM using a key in the Android Keystore**.
- **Passwords:** BCrypt on the server.
- **Release network settings:** HTTPS only, system CAs only (no user-installed CAs), and optional **certificate pinning** with a backup pin. Plain HTTP is allowed only to the emulator host, in debug builds.
- **Backups:** `allowBackup="false"` and data-extraction rules keep HR data out of cloud backup and device transfer.
- **Rooted phones:** the live build warns but doesn't block, since blocking can always be bypassed and would lock out developers.
- **Sign-out:** revokes the refresh token on the server and wipes the local database and receipt photos.

---

## Not included, and how to add it

- **Firebase** (crash reporting, push notifications): needs a Firebase project. Add `google-services.json` and the Crashlytics/FCM dependencies. A push could simply trigger the existing `SyncWorker`.
- **Company single sign-on (OAuth2/OIDC):** needs the company's identity provider. Spring Security's resource server already validates JWTs, so it would accept the IdP's tokens, and the app would use AppAuth with PKCE.
- **iOS:** the shared module is pure Kotlin. Moving it to Kotlin Multiplatform (kotlinx-datetime instead of `java.time`) would let a SwiftUI app reuse the same rules.
