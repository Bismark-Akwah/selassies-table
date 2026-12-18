# Selassie's Table: Reservations API

Submission for the **Spring Web Fundamentals** applied lab: the starter API extended with a retry-safe
**reserve a table** feature, reservation history and table availability.

## What this is

The layered Spring Boot API (Spring Boot 4.1, JDK 21) that Selassie's Table's booking app uses: controller,
service and repository layers, request and response DTOs with validation, and a global error handler. It
stores data in memory, so data does not survive a restart (see the design rationale).

## Running it

Needs JDK 21 and Maven.

```bash
mvn spring-boot:run      # starts the API on http://localhost:8080
mvn test                 # runs all 165 tests, including the 13 original ones
```

The API description is at `http://localhost:8080/swagger-ui.html`. The same spec is committed as
[docs/openapi.yaml](docs/openapi.yaml). A test fails if the two differ. After an intentional API change,
regenerate it:

```bash
mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true
```

## Documentation

| Document | What it covers |
| --- | --- |
| [docs/API-DESIGN.md](docs/API-DESIGN.md) | The API design note: resources, endpoints, order of checks, what a repeated request does |
| [docs/DESIGN-RATIONALE.md](docs/DESIGN-RATIONALE.md) | Why: retry safety, concurrency, status codes, history, the coming waitlist, decisions and limitations |
| [docs/TEST-NOTES.md](docs/TEST-NOTES.md) | What is tested, measured coverage, and what the tests do not prove |
| [docs/openapi.yaml](docs/openapi.yaml) | The OpenAPI 3.1 spec, including every error response the API raises |

## Endpoints

New:

| Method | Path | What it does |
| --- | --- | --- |
| POST | `/api/tables/{tableId}/reservations` | **Reserve a table.** Requires an `Idempotency-Key` header (UUID); a retry with the same key never books twice |
| GET | `/api/reservations/{id}/history` | Every change to a reservation, including cancelled ones |
| GET | `/api/availability?date=&time=&partySize=` | Tables free for a party at a date and time, smallest first |

Existing, with the same URIs and behaviour for every normal request:

| Method | Path | What it does |
| --- | --- | --- |
| GET | `/api/tables` | List the tables |
| GET | `/api/tables/{id}` | Fetch one table |
| POST | `/api/tables` | Add a table |
| PUT | `/api/tables/{id}` | Change a table |
| DELETE | `/api/tables/{id}` | Remove a table |
| GET | `/api/reservations` | List confirmed reservations (optional `?date=YYYY-MM-DD`) |
| GET | `/api/reservations/{id}` | Fetch one reservation |
| POST | `/api/reservations` | Make a reservation (not retry-safe; prefer the new endpoint) |
| PUT | `/api/reservations/{id}` | Change a reservation |
| DELETE | `/api/reservations/{id}` | Cancel a reservation (kept in history, no longer erased) |

What changed for the existing endpoints, and why, is listed in
[docs/DESIGN-RATIONALE.md, section 5](docs/DESIGN-RATIONALE.md#5-existing-endpoints). In short: a booking for a
table and time that is already taken now gets **409** on every write path, and every error the API raises uses one
`ApiError` shape with a stable `code`.

### Example: reserve a table

Generate one new UUID per booking attempt (`uuidgen`, or `[guid]::NewGuid()` in PowerShell) and reuse it
only for retries of that attempt:

```bash
BOOKING_ATTEMPT=$(uuidgen)
curl -i -X POST http://localhost:8080/api/tables/3/reservations \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: $BOOKING_ATTEMPT" \
  -d '{"date":"2027-01-15","time":"19:30","partySize":3,"guestName":"Yaa Boateng","phone":"0209988776"}'
```

The first call returns `201 Created` with `Location: http://localhost:8080/api/reservations/{id}`. Sending exactly the same call again
returns the same `201` and body with `Idempotent-Replayed: true`, and creates nothing.
