# RAPIDRESQ

**Smart Emergency Response and Rescue Coordination System**

RAPIDRESQ is a web application that brings citizens, dispatch operators, rescue teams and administrators
together in one place during an emergency. Every report gets a priority score so the most urgent case comes
first, a rescue team can never be sent to two jobs at once, and every step is recorded.

> CSE 3220 · Software Engineering & Project Management · Khulna University of Engineering & Technology
>
> **Presented by** Md. Khorshed Sheikh (2207013) · Zaina Rahman (2207021) · Tanha Islam Sinthi (2207023)
>
> **Supervised by** Nazirul Hasan Shawon, Assistant Professor · Nabil Faiyaz Sadi, Lecturer
>
> **Live app:** https://rapidresq-hbmn.onrender.com (free plan: the first request after a quiet period can take about a minute)

---

## Contents

1. [Features](#features)
2. [Tech stack](#tech-stack)
3. [Architecture](#architecture)
4. [Project structure](#project-structure)
5. [Data model](#data-model)
6. [How it works](#how-it-works)
7. [Getting started](#getting-started)
8. [Configuration](#configuration)
9. [REST API](#rest-api)
10. [Testing](#testing)
11. [Monitoring](#monitoring)
12. [Deployment on Render](#deployment-on-render)
13. [Contributing: repository guidelines](#contributing-repository-guidelines)
14. [Team](#team)
15. [Known limitations](#known-limitations)

---

## Features

| Role | What they can do |
|---|---|
| **Citizen** | Register, report an emergency (type, place or browser GPS location, severity, urgency, people affected), follow their own reports, get a notification at every step |
| **Operator** | Command center with live counters and a priority queue; verify or reject reports (with a reason); dispatch an available team or reassign with a written reason; log emergencies that come in by phone |
| **Rescue team** | Acknowledge, start and resolve assignments with notes; set the team to available, off duty or out of service |
| **Admin** | Manage users and roles, manage rescue teams, read the audit log |

Highlights:

- **Priority score (0–100)** for every report, with a factor-by-factor breakdown for operators.
- **No double-booking:** the team row is locked while a dispatch is saved, so two operators cannot send the same team twice.
- **Strict incident life cycle** enforced by a single state machine.
- **Notifications** sent only after an action is saved, so a notification problem can never undo a rescue action.
- **Status history and audit log** for every incident, assignment and team change.
- **Live monitoring** with Prometheus and Grafana, including an active-users gauge.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 25, Spring Boot 3.5 (Web MVC, Security, Data JPA, Validation, Actuator), Springdoc OpenAPI |
| Database | PostgreSQL 16; tables created by Hibernate from the entity classes |
| Frontend | One Thymeleaf page (`templates/index.html`) with plain JavaScript modules (single-page app) |
| Testing | JUnit 5, Mockito, Spring MockMvc, integration tests against a real PostgreSQL database, JaCoCo |
| DevOps | Docker, Docker Compose, GitHub Actions, Render |
| Monitoring | Spring Boot Actuator, Micrometer, Prometheus, Grafana (Grafana Cloud for the live site) |

## Architecture

RAPIDRESQ is a **layered modular monolith**: one Spring Boot application (one JAR, one Docker image, one
Render service), with the code split into packages by role.

```
Browser (index.html + JavaScript modules)
   │  REST calls to /api/v1/... with the session cookie and a CSRF token
   ▼
Spring Security      URL rules, sign-in, role checks
   ▼
Controllers          REST endpoints; @PreAuthorize on role-specific endpoints
   ▼
Services             business rules, transactions, design patterns
   ▼
Repositories         Spring Data JPA
   ▼
PostgreSQL 16
```

Design patterns used:

| Pattern | Where | Why |
|---|---|---|
| Strategy | `citizen/service/priority/*PriorityStrategy` | Each emergency type has its own scoring rule |
| Template Method | `AbstractPriorityStrategy.assess()` | The same scoring steps in the same order for every type |
| Factory | `PriorityStrategyFactory`, `NotificationFactory` | One place picks the scoring rule or writes the message |
| Observer | `common/event/*Event` + `IncidentNotificationListener` | Notifications react to events after the transaction commits |
| Singleton | `IncidentStateMachine.getInstance()` | One shared rulebook of allowed status changes |
| Proxy | `CachingDashboardProxy` | Reuses dashboard results for 10 seconds |
| Adapter | `UserPrincipal` | Fits our `User` to Spring Security |

## Project structure

Java code lives in `src/main/java/com/rapidresq/`, organised by role:

```
src/main/java/com/rapidresq/
├── citizen/      reports, priority score (service/priority/), notifications
├── operator/     state machine, verify/reject/cancel, dispatch, dashboards, access policy
├── rescueteam/   rescue teams, assignments (acknowledge, start, resolve), availability
├── admin/        users, audit log, first administrator, demo data
└── common/       security, configuration, events, exceptions, monitoring, page routing
src/main/resources/
├── application.yml, application-dev.yml, application-prod.yml
├── templates/index.html            the only HTML page
└── static/                         css/app.css, js/app.js (router), js/api.js (API client), js/pages/*
src/test/java/com/rapidresq/        unit tests and integration tests (integration/*L1Test)
monitoring/                         Prometheus config, Grafana provisioning and dashboards
.github/workflows/ci.yml            GitHub Actions pipeline
.github/integration-tests/          integration test plan and run scripts
Dockerfile · compose.yaml · render.yaml · .env.example
```

## Data model

| Table | Entity | Holds |
|---|---|---|
| `users` | `admin/entity/User` | Name, email, BCrypt password hash, role, team link, active flag |
| `incidents` | `citizen/entity/Incident` | Category, details, location, severity, urgency, people, priority score and level, status, reference (e.g. `RR-000015`) |
| `rescue_teams` | `rescueteam/entity/RescueTeam` | Name, type, base, availability, active flag |
| `assignments` | `rescueteam/entity/Assignment` | Which team is sent to which incident, by whom, its status and timestamps |
| `incident_status_history` | `operator/entity/IncidentStatusHistory` | Every status change: from, to, who, when, why |
| `notifications` | `citizen/entity/Notification` | In-app notifications per user |
| `audit_logs` | `admin/entity/AuditLog` | Who did what and when (incident, assignment and team actions) |

`incidents`, `rescue_teams` and `assignments` carry a version number (`@Version`) for safe concurrent updates.

## How it works

### Priority score

```
score = category + severity + urgency + people affected + bonus   (kept between 0 and 100)
```

| Part | Points |
|---|---|
| Category | Fire 15 · Natural disaster 15 · Medical 12 · Road accident 12 · Other 5 |
| Severity | Low 5 · Moderate 15 · High 25 · Critical 35 |
| Urgency | Low 5 · Medium 12 · High 20 · Immediate 30 |
| People affected | 0 → 0 · 1 → 4 · 2–5 → 8 · 6–20 → 14 · 21+ → 20 |
| Bonus +5 | Fire: anyone at the scene · Medical: urgency Immediate · Road: 3+ people · Disaster: 20+ people |

Levels: **LOW** 0–34 · **MEDIUM** 35–54 · **HIGH** 55–74 · **CRITICAL** 75–100.
Example: a fire, High severity, Immediate, 8 people at the scene → 15 + 25 + 30 + 14 + 5 = **89, CRITICAL**.

Code: `PriorityEngine` → `PriorityStrategyFactory` → `AbstractPriorityStrategy` and one strategy class per category.

### Incident life cycle

```
REPORTED → VERIFIED → ASSIGNED → IN_PROGRESS → RESOLVED
    │          │          ▲  │          │
    │          │          └──┘ reassign │ reassign → ASSIGNED
    ├─→ REJECTED ←┘
    └─→ CANCELLED  (also from VERIFIED, ASSIGNED or IN_PROGRESS)
RESOLVED, REJECTED and CANCELLED are final.
```

| Change | Who | Code |
|---|---|---|
| Verify / reject / cancel | Operator or admin (reject and cancel need a reason) | `IncidentOperationsService` |
| Dispatch / reassign → ASSIGNED | Operator or admin | `DispatchService` |
| Start → IN_PROGRESS | Assigned team | `AssignmentService.start` |
| Resolve → RESOLVED (team becomes AVAILABLE again) | Assigned team, with notes | `AssignmentService.resolve` |

Allowed moves live in `IncidentStateMachine`; every change goes through `IncidentLifecycleService`, which also
writes the status history and audit log. An illegal move returns **409 Conflict**.
A reporter can cancel their own report while it is still `REPORTED` through the API (`DELETE /api/v1/incidents/{id}`).

### Dispatch and double-booking

`DispatchService.assign()` runs in one transaction: it locks the team row (`PESSIMISTIC_WRITE`), checks the team is
active and `AVAILABLE`, saves the assignment, sets the team to `DISPATCHED` and the incident to `ASSIGNED`, and
writes history and audit. If two operators pick the same team at once, the second waits for the lock, then sees
the team is `DISPATCHED` and gets **409**. If two teams are sent to the same incident at once, the incident's
version check stops the second save (**409 CONCURRENT_MODIFICATION**). Team rows are always locked in id order
to avoid deadlocks.

### Notifications

Services publish events (`IncidentReportedEvent`, `IncidentStatusChangedEvent`, `IncidentAssignedEvent`,
`AssignmentAcknowledgedEvent`). `IncidentNotificationListener` handles them with
`@TransactionalEventListener(phase = AFTER_COMMIT)` in a new transaction, and `NotificationFactory` writes the
messages. Notifications are in-app only.

## Getting started

### Prerequisites

- Docker Desktop (recommended), or
- Java 25 and a PostgreSQL 16 database (Maven is included through the wrapper `mvnw`)

### Run with Docker Compose

```bash
cp .env.example .env          # then set POSTGRES_PASSWORD and the Grafana password
docker compose up --build
```

| Service | URL |
|---|---|
| RAPIDRESQ | http://localhost:8080 |
| Swagger UI (dev profile) | http://localhost:8080/swagger-ui.html |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 |

Stop everything with `docker compose down` (add `-v` to also delete the database volume).

### Run from the IDE or Maven

Start only the database, then run the app on your machine:

```bash
docker compose up -d db
SPRING_DOCKER_COMPOSE_ENABLED=false DB_PASSWORD=<your POSTGRES_PASSWORD> ./mvnw spring-boot:run
```

The `dev` profile is the default. If you leave Spring Boot's Docker Compose support on, it starts the containers
in `compose.yaml` itself when you run the app.

### Demo accounts (dev profile only)

When the database is empty and `SEED_DEMO_DATA=true`, `DevDataSeeder` creates six rescue teams, sample incidents
and these accounts. They are never created with the `prod` profile.

| Role | Email | Password |
|---|---|---|
| Admin | admin@rapidresq.local | Admin@12345 |
| Operator | operator@rapidresq.local, operator2@rapidresq.local | Operator@12345 |
| Citizen | citizen@rapidresq.local, citizen2@rapidresq.local | Citizen@12345 |
| Rescue team | fire.team@, medic.team@, sar.team@, highway.team@, disaster.team@rapidresq.local | Rescue@12345 |

On the sign-in page, choose the account type first, then enter the email and password.

## Configuration

Settings live in `src/main/resources/application*.yml` and are overridden with environment variables.
Copy `.env.example` to `.env` for local runs. **Never commit `.env`** (it is in `.gitignore`).

| Variable | Purpose |
|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Local PostgreSQL container |
| `SPRING_PROFILES_ACTIVE` | `dev` (demo data, debug logs, metrics on port 8081) or `prod` (no demo data, Swagger off) |
| `SEED_DEMO_DATA`, `SEED_RESET` | Dev only: create demo data on an empty database / wipe and re-seed |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | First administrator, created on start-up while no administrator exists (password 8–72 characters with a letter and a digit) |
| `BACKEND_PORT`, `DB_PORT` | Host ports for the app and database |
| `PROMETHEUS_PORT`, `GRAFANA_PORT`, `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | Local monitoring |
| `PROMETHEUS_SCRAPE_TOKEN` | Bearer token required to read `/actuator/prometheus` in production |
| `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` | Production: set to `health,info,prometheus` to expose metrics |
| `CORS_ALLOWED_ORIGINS` | Allowed browser origins (on Render, the site's own address by default) |
| `SESSION_TIMEOUT` | Idle session timeout (default `60m`) |
| `AUTH_RATE_LIMIT_MAX_ATTEMPTS`, `AUTH_RATE_LIMIT_WINDOW` | Failed sign-ins allowed per window (default 10 in `PT5M`) |
| `DASHBOARD_CACHE_TTL` | Dashboard cache time (default `PT10S`) |
| `FORWARD_HEADERS_STRATEGY` | `native` behind a reverse proxy such as Render |

## REST API

All endpoints are under `/api/v1`, use JSON, and are listed in Swagger UI (`/swagger-ui.html`, dev profile).
Browsers sign in with the form on `/login` and send a CSRF token with every change; REST clients can use HTTP Basic.
Not signed in → **401**, wrong role or not the owner → **403**.

| Area | # | Requests | Purpose |
|---|---|---|---|
| Incidents | 5 | `POST /incidents` · `GET /incidents` · `GET /incidents/{id}` · `POST /incidents/{id}/status` · `DELETE /incidents/{id}` | Report, search and open incidents; verify, reject or cancel |
| Assignments | 6 | `POST /assignments` · `GET /assignments` · `GET /assignments/{id}` · `POST /assignments/{id}/acknowledge`, `/start`, `/resolve` | Dispatch or reassign a team; the team accepts, starts and resolves |
| Rescue teams | 9 | `GET /rescue-teams`, `/mine`, `/{id}`, `/{id}/members`, `/{id}/assignments` · `POST` · `PUT /{id}` · `DELETE /{id}` · `PATCH /{id}/availability` | View and manage teams; change availability |
| Users | 9 | `GET`, `PUT /users/me` · `PUT /users/me/password` · `GET /users`, `/users/{id}` · `POST` · `PUT /{id}` · `PATCH /{id}/status` · `DELETE /{id}` | Own profile and password; admin manages accounts |
| Dashboards | 3 | `GET /dashboard/citizen`, `/operator`, `/rescue-team` | Numbers for each role's home page |
| Auth | 2 | `POST /auth/register` · `GET /auth/me` | Create a citizen account; current user |
| Notifications | 2 | `GET /notifications` · `PATCH /notifications/{id}/read` | List notifications; mark as read |
| Audit log | 1 | `GET /audit-logs` | Admin searches the history |
| Monitoring | 1 | `POST /monitoring/heartbeat` | Active-user heartbeat from the browser |

Errors use one JSON shape (`ApiError`): 400 invalid input, 401, 403, 404, 409 business rule or conflict, 429 too many sign-in attempts.

## Testing

155 automated tests: **126 unit tests** and **29 integration tests**.

- **Unit tests** (`*Test`) test one class at a time with Mockito; no database needed.
- **Integration tests** (`src/test/java/com/rapidresq/integration/*L1Test`) start the whole application with
  `@SpringBootTest` and MockMvc against a **real PostgreSQL database** (not H2).

Run them against a local test database (`rapidresq_test`, user and password `rapidresq`, as in CI):

```bash
TEST_DB_URL=jdbc:postgresql://localhost:5432/rapidresq_test ./mvnw verify
```

Reports: `target/surefire-reports/`. Coverage (JaCoCo): `target/site/jacoco/index.html`.
More detail: [`.github/integration-tests/integration-test-plan.md`](.github/integration-tests/integration-test-plan.md).

## Monitoring

```
RAPIDRESQ (Actuator + Micrometer)  →  /actuator/prometheus  →  Prometheus (scrapes every 15 s)  →  Grafana
```

- The app publishes HTTP request rates and response times (with histograms), errors, JVM memory, CPU and the
  database connection pool.
- **Active users:** every open browser tab sends `POST /api/v1/monitoring/heartbeat` every 30 seconds.
  `ActiveUserMetrics` keeps only a SHA-256 fingerprint of each session and exposes the gauge
  `rapidresq.active.users` (sessions seen in the last 90 seconds). Several tabs of one browser count once, and
  the count resets when the app restarts.
- The Grafana dashboard **RAPIDRESQ Live Monitoring** has six panels: active users, CPU, JVM heap, response time
  (p95), requests per second and 5xx error rate.

### Local monitoring

`docker compose up --build -d` also starts Prometheus and Grafana. In the `dev` profile the metrics are served on
management port 8081 inside the Docker network, and Prometheus reads them as configured in
`monitoring/prometheus.yml`. Open Grafana at http://localhost:3000 and choose **RAPIDRESQ Live Monitoring**. The
default local login is `admin` / `rapidresq-local`; override it with `GRAFANA_ADMIN_USER` and
`GRAFANA_ADMIN_PASSWORD` in `.env`. Prometheus is at http://localhost:9090. Both are bound to `127.0.0.1` only.

### Remote monitoring with Grafana Cloud

The live app stays on Render; Grafana Cloud's hosted metrics service scrapes it, so no Prometheus or Grafana
container runs on Render.

1. In Render, set `PROMETHEUS_SCRAPE_TOKEN` to a long, random secret. The Blueprint exposes `/actuator/prometheus`
   only when `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` is `health,info,prometheus`, and `MetricsScrapeTokenFilter`
   rejects requests without the matching Bearer token (compared in constant time). Never commit the token.
2. Deploy. The metrics URL is `https://rapidresq-hbmn.onrender.com/actuator/prometheus`.
3. In Grafana Cloud, add the **Metrics Endpoint** integration with that URL, choose **Bearer** authentication and
   enter the same token. Test and save the scrape job.
4. Import `monitoring/grafana/cloud/rapidresq-dashboard-import.json` and map its **Prometheus** input to the data
   source created by the Metrics Endpoint integration.

The free Render service can sleep or restart, which leaves gaps in the remote metrics history.

## Deployment on Render

The app is deployed with a Render **Blueprint** (`render.yaml`):

1. In Render choose **New → Blueprint** and select this repository.
2. Render creates a free PostgreSQL database (`rapidresq-db`) and a Docker web service (`rapidresq`), both in
   Singapore, and passes the database connection details to the service automatically.
3. Enter the values marked `sync: false`: `ADMIN_EMAIL`, `ADMIN_PASSWORD` and `PROMETHEUS_SCRAPE_TOKEN`.
4. The service runs with the `prod` profile (empty database, no demo accounts), `FORWARD_HEADERS_STRATEGY=native`
   for HTTPS behind Render's proxy, and `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75`.
5. Render builds the `Dockerfile` (stage 1: build the JAR with Java 25 JDK; stage 2: run it on a Java 25 JRE).
6. Traffic switches to a new version only when `/actuator/health` reports `UP`.
7. **Every commit on `main` deploys automatically** (`autoDeployTrigger: commit`).

On the first start Hibernate creates the tables and `AdminBootstrap` creates the first administrator. Changing
`ADMIN_PASSWORD` later does not change an existing administrator's password.

## Contributing: repository guidelines

### Workflow

```
branch → commits → push → pull request → CI (all tests) → review and approval → merge into main → Render deploys
```

### Branch protection (GitHub ruleset "Main")

- `main` cannot be deleted or force-pushed.
- Every change goes through a pull request with at least **one approval**.
- The status check **Build and test (Java 25)** must pass, on a branch that is up to date with `main`.

### Continuous integration (`.github/workflows/ci.yml`)

Runs on every push, every pull request and on demand: starts PostgreSQL 16, sets up Java 25 (Temurin), runs
`mvn verify` (all tests) and uploads the test reports.

### Branch names

`feature/<area>` for features (e.g. `feature/citizen`, `feature/geolocation`), `chore/<task>` for setup and
maintenance (e.g. `chore/render-deploy`), `refactor/<topic>` for refactoring.

### Commit messages

`<type>-<area>: <what changed>`, for example:

```
feat-operator: add team dispatch service and API
feat-citizen: enable browser geolocation for incident reports
test-operator: ...
```

Types: `feat`, `test`, `fix`, `ci`, `chore`, `build`. Areas: `citizen`, `operator`, `rescueteam`, `admin`,
`common`, `frontend`, `github`, `render`.

### Rules

- Keep secrets out of Git: use `.env` locally and the Render dashboard in production.
- A pull request can be merged only when CI passes, so new code should come with tests.
- Keep status rules in `IncidentStateMachine` and status changes in `IncidentLifecycleService`.

## Team

### Presented by

| Name | Roll | Main areas |
|---|---|---|
| Md. Khorshed Sheikh | 2207013 | Citizen reporting, priority engine, shared security code, CI pipeline, Render blueprint |
| Zaina Rahman | 2207021 | Rescue team module (assignments, availability), admin users and audit log |
| Tanha Islam Sinthi | 2207023 | Operator dashboard and dispatch, web interface, Prometheus and Grafana monitoring |

### Supervised by

- **Nazirul Hasan Shawon**, Assistant Professor
- **Nabil Faiyaz Sadi**, Lecturer

Department of Computer Science and Engineering, Khulna University of Engineering & Technology (KUET).

## Known limitations

- No alerting yet when errors or response times rise (next step: Prometheus alert rules).
- Notifications are in-app only (no SMS or push).
- No live location tracking for rescue teams.
- The schema is updated by Hibernate (`ddl-auto: update`) rather than versioned migrations such as Flyway.
- Citizens can cancel a report only through the API; the interface shows Cancel to staff.
- No automated test runs two dispatches at the same moment, and the database has no unique index for one active
  assignment per team or incident; double-booking is prevented by row locks and version checks.
- The free Render plan sleeps when idle.
