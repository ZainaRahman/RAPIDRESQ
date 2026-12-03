# Integration Test Plan

## Coverage and approach

RAPIDRESQ has a Spring MVC controller layer, services (with the State, Strategy, Observer, Proxy and Singleton
patterns), Spring Data JPA repositories and a PostgreSQL database.

Tests are split into two layers, as in the University Management System project:

- **Unit tests** (`*Test` in the `service`, `entity` and `security` packages) test one class at a time with
  Mockito mocks. They need no database.
- **Layer 1 integration tests** (`*L1Test` in `src/test/java/com/rapidresq/integration`, tagged `Layer1`) start the
  whole application with `@SpringBootTest` and `MockMvc`: the real security configuration, controllers, services and
  repositories, against a **real PostgreSQL database** (no H2). Hibernate creates the tables from the entities when
  the tests start (`ddl-auto: create-drop`), and every test starts with empty tables.

Test users act like REST clients and send HTTP Basic credentials. The sign-in tests post the real `/login` form,
with and without a CSRF token, like a browser does.

## Components and scenarios

| Test class | Component interaction | Main scenarios |
|---|---|---|
| `AuthenticationL1Test` | Browser / REST client → Spring Security → AuthService → PostgreSQL | Registration stores a BCrypt hash; form sign-in starts a session; wrong password or wrong account type is refused and audited; deactivated users cannot sign in; signed-out visitors are redirected to `/login` and API calls get 401; HTTP Basic works without a CSRF token; browser requests without a CSRF token are rejected; sign-out ends the session; password change needs the current password |
| `AuthorizationL1Test` | Each role → secured controllers → access policy | Citizens only see their own incidents and cannot use operator or admin endpoints; operators cannot use admin endpoints; rescue teams only see their own assignments; notifications only reach their recipient; admins manage users and teams |
| `IncidentLifecycleL1Test` | Citizen → operator → rescue team, through all services and the database | Full report → verify → dispatch → acknowledge → start → resolve flow with priority, history, notifications and audit; reporter cancellation rules; reassignment; unavailable or busy teams; invalid status changes; search and paging; dashboards |
| `DesignPatternWiringL1Test` | Spring context | The hand-written Singleton (state machine) and Proxy (dashboard cache) are the beans Spring injects |

## Setup and execution

- JDK 25 and the Maven Wrapper.
- A PostgreSQL 16 database named `rapidresq_test` (user `rapidresq`, password `rapidresq` by default). Override with
  the `TEST_DB_URL`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD` environment variables.
- To use your own PostgreSQL, create the database once in `psql`:
  `CREATE DATABASE rapidresq_test;`
- Run all tests (unit + Layer 1): `.\mvnw.cmd verify`
- Run only Layer 1: `.\mvnw.cmd verify -Dgroups=Layer1`
- Runners that start a throwaway PostgreSQL container with Docker when `TEST_DB_URL` is not set:
  `.\.github\integration-tests\run-layer1-tests.ps1` and `bash .github/integration-tests/run-layer1-tests.sh`.
- GitHub Actions (`.github/workflows/ci.yml`) starts PostgreSQL as a service container and runs `./mvnw verify`.
