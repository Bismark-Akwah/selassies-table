# Test Notes

## Running the tests

```bash
mvn test
```

The suite has **165 tests**, all passing (run on 2026-12-18). That count includes the **13 original tests**
(`ReservationApiTest`, `TableApiTest`), which are unmodified and still pass. Their files are identical to
the starter baseline commit.

Each feature was built **test-first**: its tests were written and run, failed for the expected reason, and
only then was the code written to make them pass.

## What is tested

| Test class | Tests | Covers |
| --- | --- | --- |
| `ReserveTableApiTest` | 18 | The new endpoint: happy path, a party exactly filling the table, later today accepted; **retry safety** (same key replays with `Idempotent-Replayed`, a different request with the same key returns 422, a failed attempt is not remembered, a retry after cancellation replays without re-booking); **every error the service raises, and the main 400 cases** (404 table, 409 slot taken, including by a legacy booking, 422 party too large, 400 for past date, earlier time today, missing key, non-UUID key, invalid body, missing `partySize`); error timestamps come from the application clock |
| `ReservationConcurrencyTest` | 80 | 4 races, each repeated 20 times on a fresh slot with 20 threads released together, calling the service directly: many legacy bookings for one slot (one succeeds, 19 are refused as slot taken); a move and 19 creates for the same slot (one wins); 20 simultaneous retries with **one** key (exactly one reservation, and every caller gets it); 20 diners with different keys (one succeeds, 19 are refused) |
| `SlotConflictApiTest` | 7 | The slot rule on the **legacy** endpoints: 409 on a taken slot, a retried legacy POST creates no duplicate, a different time or table is allowed, a failed move changes nothing, an update that keeps its own slot is allowed, cancelling frees the slot |
| `ReservationHistoryApiTest` | 8 | Created, updated and cancelled events with before and after states, in order; a cancelled reservation disappears from the lists and can't be changed or cancelled again, but its history is kept; a seed reservation's history is empty; unknown id returns 404 |
| `AvailabilityApiTest` | 12 | Fits the party, smallest first, leaves out booked tables, another time doesn't block, cancelling frees a table, empty result; **every table it offers can actually be booked**; 400 for a past slot and for missing or invalid parameters |
| `ErrorResponseApiTest` | 15 | One `ApiError` shape with a stable `code` for 404, validation, malformed or missing JSON, impossible dates and times, text or `null` where a number belongs, a missing `partySize` or `seats` reported alongside every other missing field, bad path and query parameters; 405 and 415 are not swallowed |
| `OpenApiContractTest` | 5 | The spec states the real codes, headers and error schema. `docs/openapi.yaml` must equal what the app generates; this was checked by editing one word and watching the test fail. |
| `RestaurantTimeZoneApiTest` | 5 | "In the past" follows the **restaurant's** date and time, not UTC: with the clock in Pacific/Auckland (UTC+13), a date that is still today in UTC is rejected (for both reserving and availability), and so is an earlier time on the restaurant's current day (for reserving). This was checked by planting the bug (computing "now" in UTC): 3 of the 5 tests failed. |
| `TableLookupApiTest` | 2 | `GET /api/tables/{id}`: 200 with the table, 404 for an unknown id. The original tests only reached its 404 path; no test checked a successful lookup. |
| `ReservationApiTest`, `TableApiTest` | 8 + 5 | Original contract, unchanged |

Tests involving "now" use a fixed clock (2026-12-20 12:00 UTC: `FixedClockConfig` in Africa/Accra, or Pacific/Auckland
for the time-zone tests), so they give the same result on any day. The exception is `ReservationConcurrencyTest`,
which uses the real clock (see "Known time bomb" below).

## Coverage, measured

Measured with JaCoCo 0.8.13, run from the command line so the pom gains no plugin:

```bash
mvn org.jacoco:jacoco-maven-plugin:0.8.13:prepare-agent test org.jacoco:jacoco-maven-plugin:0.8.13:report
```

The report is written to `target/site/jacoco/index.html`. JaCoCo adds each run to `target/jacoco.exec`, so delete that file first or the figures mix in earlier runs. The figures below come from a clean run.

| | Covered |
| --- | --- |
| Lines | **98.4%** (5 lines missed) |
| Branches | **88.2%** |
| `ReservationService`, `BookingRules`, `AvailabilityService` (all booking rules) | **100%** of lines and branches |
| Every controller, service, mapper and repository | **100%** of lines |

Every line and branch the tests miss:

| Where | What | Why it matters, or not |
| --- | --- | --- |
| `GlobalExceptionHandler` | Array index in a field path; the "has an invalid value" fallback; the `int` and `long` cases of the "whole number" message; the no-path branch of a JSON mismatch | Mostly defensive paths for inputs the current DTOs barely allow (no request has a list). The `int` case (text sent for the availability `partySize` query parameter) is a realistic input, but it runs through the same line as the tested `Long` and `Integer` cases and gives the same message. Low risk. |
| `OpenApiConfig` | Creating `components` when none exist; the 5xx branch | springdoc always supplies components, and no endpoint declares a 5xx. |
| `RestaurantApiApplication.main` | Starting the real application | Tests start Spring through the test framework instead. |

A high percentage only says that lines **ran**. What the tests assert is what matters, which is why the
tables above list behaviours rather than percentages.

## What the tests do not prove

- **Concurrency tests raise confidence; they cannot prove a race is impossible.** A race shows up only if the
  threads happen to interleave badly. The tests make that likely: 20 threads released at once, repeated 20
  times. Without the lock, the two races on the existing endpoints (40 rounds at the time) caught double
  bookings in 36. The argument that the code is
  correct rests on the design (one lock around every write), and the tests support it.
- **One instance only.** No test runs two instances, because the guarantee doesn't hold there (see
  [DESIGN-RATIONALE.md](DESIGN-RATIONALE.md), section 2).
- **No restart test.** Data is in memory, so a restart loses everything. The tests don't pretend otherwise.
- **MockMvc, not a running server.** Requests go through Spring MVC, validation, JSON conversion and the
  exception handler, but not through Tomcat. Running the server was not possible in the development
  sandbox, so container-level behaviour (for example error pages for requests Spring never sees) was not
  observed.
- **No load or performance testing.** The single lock is a throughput ceiling. It is fine for one restaurant,
  but that was not measured.
- **Known time bomb.** The new endpoint's concurrency tests book dates in 2098 and 2099 against the real clock,
  so they will start failing once those dates are past.
- **The legacy endpoints' existing gaps are kept on purpose** (no capacity or past-date check). See
  DESIGN-RATIONALE.md, section 5.
