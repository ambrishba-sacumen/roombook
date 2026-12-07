# RoomBook – Meeting Room Booking API

A REST API for booking meeting rooms, with no double-booking, built on Spring Boot 3 and PostgreSQL.

**Stack:** Java 21 · Spring Boot 3 (Web, Data JPA, Security, Validation, Actuator) · PostgreSQL 16 · Flyway · springdoc-openapi · JUnit 5 · Testcontainers · Maven · Docker Compose

## Quick start

Prerequisites: Docker with Docker Compose. You also need JDK 21 to build or test outside Docker.

```bash
cp .env.example .env          # then replace every change_me with a real value
docker compose up -d --build  # starts PostgreSQL and the app
```

- API: http://localhost:8081
- Swagger UI: http://localhost:8081/swagger-ui.html
- Health check: http://localhost:8081/actuator/health

To run the app from your IDE or with Maven, start only the database and use `.env` for the settings. `application.yml` loads `.env` when you run from the project root.

```bash
docker compose up -d postgres
./mvnw spring-boot:run
```

`scripts/demo.sh` walks through every feature against the running app. It needs `curl` and `jq`.

## Configuration

`.env` holds all settings and is never committed. `.env.example` lists every variable:

| Variable | Purpose |
|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` | Database container |
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` | App datasource |
| `ROOMBOOK_ADMIN_USERNAME`, `ROOMBOOK_ADMIN_PASSWORD` | ADMIN user |
| `ROOMBOOK_USER_USERNAME`, `ROOMBOOK_USER_PASSWORD` | USER user |

The booking rules are set under `roombook:` in `src/main/resources/application.yml`: business hours 09:00–19:00, durations from 15 min to 4 h, time zone Asia/Kolkata.

## API

Every endpoint uses HTTP Basic auth. USER can read rooms and work with bookings. ADMIN can do everything USER can, and can also manage rooms.

| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/rooms` | ADMIN | Create a room |
| PUT | `/rooms/{id}` | ADMIN | Update a room |
| PATCH | `/rooms/{id}/deactivate` | ADMIN | Deactivate a room (soft delete) |
| GET | `/rooms` | USER | List rooms (paged, sortable) |
| GET | `/rooms/{id}` | USER | Get a room |
| GET | `/rooms/available?start=&end=&capacity=` | USER | Find free rooms |
| POST | `/bookings` | USER | Create a booking |
| POST | `/bookings/weekly` | USER | Create a weekly series and report conflicts |
| GET | `/bookings/{id}` | USER | Get a booking |
| POST | `/bookings/{id}/cancel` | USER | Cancel a booking (soft) |
| GET | `/bookings?roomId=&date=&organiser=` | USER | Search bookings (paged) |

Every error comes back as an RFC 9457 `ProblemDetail`.
**400** a validation or business-rule failure ·
**401/403** an auth failure ·
**404** not found ·
**409** an overlap, an inactive room, or an already cancelled booking ·
**201 + `Location`** a successful create.

## Booking rules

- Intervals are half-open `[start, end)`, so back-to-back bookings are allowed.
- Two bookings overlap when `existing.start < new.end AND existing.end > new.start`. Only CONFIRMED bookings count.
- A booking lasts from 15 min to 4 h, must fall within business hours, and cannot be in the past.
- Inactive rooms cannot be booked. A cancelled booking never blocks a slot.
- **Concurrency:** `createBooking` locks the room row (`PESSIMISTIC_WRITE`) before it checks for an overlap. A PostgreSQL exclusion constraint is a second safeguard at the database level.

## Tests

```bash
./mvnw verify
```

Docker must be running, because the integration tests start PostgreSQL with Testcontainers. The suite includes a parameterized overlap matrix, `@WebMvcTest` controller tests, `@DataJpaTest` repository tests and a concurrency test that fires simultaneous requests at the same slot.
