# API Design Note: Reserve a Table

Status: **implemented** on branch `feature/reserve-a-table`. Written before the code and confirmed at the design check-in; the implementation follows it. The reasons behind it are in [DESIGN-RATIONALE.md](DESIGN-RATIONALE.md).

## Resource model

| Resource | URI | Notes |
| --- | --- | --- |
| Reservation (existing) | `/api/reservations/{id}` | Same resource and JSON shape as today. Internally it gains a lifecycle: `CONFIRMED` → `CANCELLED`. |
| A table's reservations | `/api/tables/{tableId}/reservations` | Where the new reserve-a-table feature creates reservations. |
| Reservation history | `/api/reservations/{id}/history` | Read-only, append-only record of every change. |
| Availability *(improvement)* | `/api/availability` | Which tables are free for a slot and fit a party. |

A **slot** is the exact `(tableId, date, start time)`. At most one `CONFIRMED` reservation can hold a slot, and the rule applies to **every** write path, old and new.

## New endpoints

| Verb | URI | Success | Errors |
| --- | --- | --- | --- |
| POST | `/api/tables/{tableId}/reservations` | **201** + `Location: /api/reservations/{id}` | 400, 404, 409, 422 |
| GET | `/api/reservations/{id}/history` | 200, a list of events, oldest first | 400, 404 |
| GET | `/api/availability?date=&time=&partySize=` | 200, a list of free tables (`TableResponse`) | 400 |

### `POST /api/tables/{tableId}/reservations`

- Header `Idempotency-Key`: **required**, a UUID the client generates once per booking attempt and reuses on every retry of it.
- Body:

```json
{ "date": "2026-12-24", "time": "19:30", "partySize": 3, "guestName": "Yaa Boateng", "phone": "0209988776" }
```

- Response: the existing `ReservationResponse`, so the booking app reads it like any other reservation.

The checks run in this order. Check 1 happens before the service is called; checks 2–8 run inside one critical section:

| # | Check | Outcome |
| --- | --- | --- |
| 1 | Header missing or not a UUID; body invalid; JSON malformed | **400**, with field-level detail (except malformed JSON: `MALFORMED_REQUEST`, no fields) |
| 2 | Key seen before with the same request | **201 replay** (see below) |
| 3 | Key seen before with a different request | **422** `IDEMPOTENCY_KEY_REUSED` |
| 4 | Table does not exist | **404** |
| 5 | `partySize` is greater than the table's seats | **422** `PARTY_TOO_LARGE` |
| 6 | Date and time are in the past | **400**, field-level |
| 7 | Slot already holds a `CONFIRMED` reservation | **409** `SLOT_UNAVAILABLE` |
| 8 | Otherwise: store the reservation, its history event and the idempotency record together | **201** |

Step 2 comes before steps 4–7 on purpose. A retry of a booking that succeeded must not be told "slot taken" by its own reservation, and must not fail just because the table was edited later.

## What happens when the same request is sent twice

| Scenario | Response | Reservations created |
| --- | --- | --- |
| Same key, same body; the first attempt succeeded (e.g. the client timed out and retried) | **201**, same body, same `Location`, header `Idempotent-Replayed: true` | **1** |
| Same key, same body; the first attempt failed (400/404/409/422) | Evaluated again from scratch. A failure changed nothing, so re-running it is safe. | 0 or 1 |
| Same key, **different** body | **422** `IDEMPOTENCY_KEY_REUSED` | 0 |
| Same key, two requests **at the same moment** | They run one after the other: the first creates, the second replays it | **1** |
| Different keys, same slot (two diners) | First gets **201**; second gets **409** `SLOT_UNAVAILABLE` | **1** |
| Same key, retried after the reservation was cancelled | **201** replay of the original response; the table is **not** re-booked | 0 new |
| Legacy `POST /api/reservations` retried (it sends no key) | Second attempt gets **409**. There is no duplicate, but the client should move to the new endpoint to get a truthful replay. | **1** |

"Same body" compares the parsed request (table id plus fields), not the raw bytes. Different whitespace or field order is still the same request.

## Existing endpoints: kept, with edge-case fixes

All ten existing endpoints stay at the same URIs and answer every normal request exactly as before. Nothing is removed or replaced. Only these edge cases change:

| Endpoint | Change | Why it is safe |
| --- | --- | --- |
| `POST /api/reservations`, `PUT /api/reservations/{id}` | **409** if the slot is held by another `CONFIRMED` reservation (a PUT never conflicts with itself) | Only the double-booking case changes; every other response is identical |
| `DELETE /api/reservations/{id}` | Cancels (status `CANCELLED`) instead of erasing; still **204** | `GET` and list hide cancelled reservations, so they keep returning **404** / omitting them as today |
| Malformed JSON, wrong type in a path or query | Same **400** status, now in the `ApiError` shape | The status does not change; the body becomes consistent |
| All | OpenAPI corrected to the real codes (201/204/400/404/409/422) | Documentation only |

## Error shape

The existing `ApiError` JSON shape stays (the record moved to the `dto` package), with one added field, `code`, a stable machine-readable reason present on every error the API's handler produces:

```json
{ "timestamp": "2026-12-17T10:15:30Z", "status": 409, "error": "Conflict",
  "code": "SLOT_UNAVAILABLE", "message": "Table 3 is already reserved on 2026-12-24 at 19:30", "fields": {} }
```
