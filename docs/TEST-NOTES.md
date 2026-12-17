# Test Notes

## Running the tests

```bash
mvn test
```

The suite has **153 tests**, all passing (run on 2026-12-17). That count includes the **13 original tests**
(`ReservationApiTest`, `TableApiTest`), which are unmodified and still pass. Their files are identical to
the starter baseline commit.

Each feature was built **test-first**: its tests were written and run, failed for the expected reason, and
only then was the code written to make them pass.

## What is tested

| Test class | Tests | Covers |
| --- | --- | --- |
| `ReserveTableApiTest` | 17 | The new endpoint: happy path, a party exactly filling the table, later today accepted; **retry safety** (same key replays with `Idempotent-Replayed`, a different request with the same key returns 422, a failed attempt is not remembered, a retry after cancellation replays without re-booking); **every error path** (404 table, 409 slot taken, including by a legacy booking, 422 party too large, 400 for past date, earlier time today, missing key, non-UUID key, invalid body, missing `partySize`) |
| `ReservationConcurrencyTest` | 80 | 4 races, each repeated 20 times on a fresh slot with 20 threads released together, calling the service directly: many legacy bookings for one slot (one succeeds, 19 are refused as slot taken); a create and a move into the same slot (one wins); 20 simultaneous retries with **one** key (exactly one reservation, and every caller gets it); 20 diners with different keys (one succeeds, 19 are refused) |
| `SlotConflictApiTest` | 7 | The slot rule on the **legacy** endpoints: 409 on a taken slot, a retried legacy POST creates no duplicate, a different time or table is allowed, a failed move changes nothing, an update that keeps its own slot is allowed, cancelling frees the slot |
| `ReservationHistoryApiTest` | 8 | Created, updated and cancelled events with before and after states, in order; a cancelled reservation disappears from the lists and can't be changed or cancelled again, but its history is kept; a seed reservation's history is empty; unknown id returns 404 |
| `AvailabilityApiTest` | 12 | Fits the party, smallest first, leaves out booked tables, another time doesn't block, cancelling frees a table, empty result; **every table it offers can actually be booked**; 400 for a past slot and for missing or invalid parameters |
| `ErrorResponseApiTest` | 11 | One `ApiError` shape with a stable `code` for 404, validation, malformed or missing JSON, impossible dates and times, text or `null` where a number belongs, bad path and query parameters; 405 and 415 are not swallowed |
| `OpenApiContractTest` | 5 | The spec states the real codes, headers and error schema. `docs/openapi.yaml` must equal what the app generates; this was checked by editing one word and watching the test fail. |
| `ReservationApiTest`, `TableApiTest` | 8 + 5 | Original contract, unchanged |

Tests involving "now" use `FixedClockConfig` (2026-12-20 12:00, Africa/Accra), so they give the same result
on any day.

## Coverage, measured

Measured with JaCoCo 0.8.13, run from the command line so the pom gains no plugin:

```bash
mvn org.jacoco:jacoco-maven-plugin:0.8.13:prepare-agent test org.jacoco:jacoco-maven-plugin:0.8.13:report
```

The report is written to `target/site/jacoco/index.html`.

| | Covered |
| --- | --- |
| Lines | **97.7%** (7 lines missed) |
| Branches | **88.2%** |
| `ReservationService` (all booking rules) | **100%** of lines and branches |
| `TableReservationController`, `IdempotencyRecord` | **100%** of lines and branches |

Every line and branch the tests miss:

| Where | What | Why it matters, or not |
| --- | --- | --- |
| `TableController.get`, `TableService.get` | `GET /api/tables/{id}` is **never called by any test**, including the original ones | A real gap, inherited from the starter. Small to close. |
| `GlobalExceptionHandler` | Array index in a field path; the "has an invalid value" fallback; the `long` and `Long` cases of the "whole number" message; the no-path branch of a JSON mismatch | Defensive paths for inputs the current DTOs barely allow (no request has a list). Low risk. |
| `OpenApiConfig` | Creating `components` when none exist; the 5xx branch | springdoc always supplies components, and no endpoint declares a 5xx. |
| `RestaurantApiApplication.main` | Starting the real application | Tests start Spring through the test framework instead. |

A high percentage only says that lines **ran**. What the tests assert is what matters, which is why the
tables above list behaviours rather than percentages.

## What the tests do not prove

- **Concurrency tests raise confidence; they cannot prove a race is impossible.** A race shows up only if the
  threads happen to interleave badly. The tests make that likely: 20 threads released at once, repeated 20
  times. Without the lock, they caught double bookings in 36 of 40 rounds. The argument that the code is
  correct rests on the design (one lock around every write), and the tests support it.
- **One instance only.** No test runs two instances, because the guarantee doesn't hold there (see
  [DESIGN-RATIONALE.md](DESIGN-RATIONALE.md), section 2).
- **No restart test.** Data is in memory, so a restart loses everything. The tests don't pretend otherwise.
- **MockMvc, not a running server.** Requests go through Spring MVC, validation, JSON conversion and the
  exception handler, but not through Tomcat. Running the server was not possible in the development
  sandbox, so container-level behaviour (for example error pages for requests Spring never sees) was not
  observed.
- **Time zones are barely exercised.** Africa/Accra is UTC+0 with no daylight saving, so a bug that confused
  UTC with restaurant time would not be caught. A test with a non-UTC zone would.
- **No load or performance testing.** The single lock is a throughput ceiling. It is fine for one restaurant,
  but that was not measured.
- **Known time bomb.** The new endpoint's concurrency tests book dates in 2098 and 2099 against the real clock,
  so they will start failing once those dates are past.
- **The legacy endpoints' existing gaps are kept on purpose** (no capacity or past-date check). See
  DESIGN-RATIONALE.md, section 5.
