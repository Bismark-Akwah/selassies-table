# Design Rationale: Reserve a Table

This explains **why** the reserve-a-table feature is built the way it is. What was built is in
[API-DESIGN.md](API-DESIGN.md) and [openapi.yaml](openapi.yaml). How it is tested, and what the tests
do not prove, is in [TEST-NOTES.md](TEST-NOTES.md).

The business asked for five things:

| # | Requirement | Where it is met |
| --- | --- | --- |
| 1 | Never create a duplicate when the app retries | [Retry safety](#1-retry-safety) |
| 2 | Say clearly when a table is taken | [Status codes](#3-status-codes) (409 `SLOT_UNAVAILABLE`) |
| 3 | Keep reservation history so disputes can be reconstructed | [History](#4-reservation-history) |
| 4 | Leave room for a waitlist without a redesign | [The coming waitlist](#6-the-coming-waitlist) |
| 5 | Don't disturb the existing endpoints | [Existing endpoints](#5-existing-endpoints) |

---

## 1. Retry safety

### The problem

A phone on a weak connection sends "book table 3", the booking succeeds, and the response is lost. The
app cannot tell "it failed" from "it worked but I never heard back", so it sends the request again.
Without protection, that retry books a second time.

### The mechanism: a required `Idempotency-Key`

`POST /api/tables/{tableId}/reservations` requires an `Idempotency-Key` header: a UUID the app generates
**once per booking attempt** and sends unchanged on every retry of that attempt. This follows the IETF
draft *The Idempotency-Key HTTP Header Field* (draft-ietf-httpapi-idempotency-key-header).

| The server receives… | It answers | Why |
| --- | --- | --- |
| A new key | Runs the booking normally | |
| A known key with the **same** request | **201** with the stored original body, a `Location` for the same reservation, and `Idempotent-Replayed: true`. Nothing new is created. | The client is told what really happened the first time. |
| A known key with a **different** request | **422** `IDEMPOTENCY_KEY_REUSED` | Replaying would answer a question the client didn't ask, and booking would break the key's promise. The draft names 422 for this. |
| No key, or a key that isn't a UUID | **400** | The draft names 400 for a missing key. UUIDs make accidental collisions between apps practically impossible. |

Design choices inside the mechanism:

- **Only successful bookings are recorded.** A failed attempt (400/404/409/422) changed nothing, so running
  it again with the same key is harmless, and is evaluated afresh: if the slot was freed in between, the retry
  can now succeed (`aFailedAttemptIsNotRememberedSoTheSameKeyCanSucceedLater`).
- **The original response is stored, not re-read.** A retry gets exactly what the first call returned, even if
  the reservation was changed or cancelled since. A retry after cancellation replays; it does **not** quietly
  book the table again (`aRetryAfterCancellationReplaysAndDoesNotRebook`).
- **"Same request" compares the parsed request**, as record equality on `ReserveTableRequest` plus the table id,
  not the raw bytes. Different whitespace or field order is still the same request.
- **The key is checked first**, before the table, capacity, date and slot checks. Otherwise a retry of a booking
  that succeeded would be refused with 409 by its *own* reservation.
- **Simultaneous requests with one key are serialized**, not rejected. The draft allows answering 409 while the
  first request is in flight. Because every write already runs under one lock (section 2), the second request
  simply waits, finds the first one's record and replays it, which is more useful to the client.
- **Keys never expire** (agreed). The draft recommends expiry; in an in-memory store that only lives as long as
  the process, there is nothing to gain from it yet. With a database, records would get a retention period
  (for example 24 hours) and a cleanup job.
- **The key is not scoped to a client**, because the API has no authentication. Random UUIDs cannot realistically
  be guessed, but with accounts the key should be scoped per client.

### The existing `POST /api/reservations`

It has no key and must keep working for the current app, so it cannot replay. It is still **safe** from
duplicates: a retry hits the slot rule and gets **409**. It is not *truthful* (the client is told "taken" about
its own booking), so the OpenAPI spec labels it "not retry-safe" and points new clients to the new endpoint.

---

## 2. Concurrency: why a single lock

The slot rule ("at most one confirmed reservation per table, date and exact start time") is a
**check-then-act**: is the slot free? Then save. Two requests can both pass the check before either saves.

This was measured, not assumed. With the check in place but no lock, the two races on the existing endpoints (2 scenarios × 20 rounds,
measured before the reserve endpoint existed) produced a double booking in **36 of 40** rounds, in the worst
round **17 reservations for one slot**. With the lock, every round of all four races now in the suite passes.

All writes to reservations (legacy create, update and cancel, and the new reserve) run inside one
`ReentrantLock` in `ReservationService`, so "check, then save the reservation, its history event and its
idempotency record" is one step that no other write can interleave with.

That is isolation, not rollback. There is no transaction: if a save in the middle of that step threw, the
earlier saves would stay. With in-memory maps that is limited to JVM-level failures such as running out of
memory, and even then the result is not a duplicate: a reservation saved without its key record makes a retry
answer 409 instead of replaying. With a database, all three saves would be one transaction.

| Alternative | Why not |
| --- | --- |
| No lock, trust the check | Measured above: it double-books. |
| `@Transactional` | The app has no transaction manager or database; it wouldn't make in-memory maps atomic. |
| A lock per slot | An update moves a reservation between two slots, so it would need two locks in a fixed order to avoid deadlock. A restaurant's booking volume doesn't need that throughput. |
| `putIfAbsent` on a slot index | A second structure that update, cancel and the key records would all have to keep in step. One lock is simpler and obviously correct. |

Reads (`GET`, list, history, availability) take no lock. The stores are thread-safe and `Reservation` is
immutable, so a reader always sees a whole object. A reader can briefly see a new reservation a moment
before its history event is appended.

**The limit:** the lock lives in one JVM. Two running instances would not coordinate. With a database the
guarantee would move into the database: a unique index on `(table_id, date, time)` for confirmed
reservations, and a unique constraint on the idempotency key, both written in one transaction.

### How the service layer is split

The lock decides where the line falls. Everything that must happen as one step stays in the class that owns
the lock; anything that doesn't write, or doesn't need the lock, lives in its own class.

| Class | Job | Holds the lock? |
| --- | --- | --- |
| `ReservationService` | Every reservation write (create, update, reserve, cancel) and its history and key records, plus list, read by id, and history | **Owns it** |
| `BookingRules` | The rules a booking must meet: the one definition of a free slot, and "not in the past". Checks only, no writes | No. Called *inside* the lock by `ReservationService`, outside it by availability |
| `AvailabilityService` | The read-only availability query | No: it is advice; `reserve` checks again under the lock |
| `mapper.ReservationMapper`, `mapper.TableMapper` | Turn internal objects into response objects, so entities never reach a controller | No: pure functions |

History recording and idempotency records stay in `ReservationService` on purpose. They must be written in the
same locked step as the reservation, and a separate class would only be safe if every caller remembered to
hold someone else's lock.

The project-wide rule: **services decide, mappers convert.** Every conversion from a model object to a
response lives in the `mapper` package; the starter's `TableService.toResponse` moved there too, with no change
in behaviour. Building a model object from a request stays in the services, because doing so involves
decisions (a new id or the one in the URI, the status `CONFIRMED`). `GlobalExceptionHandler` builds `ApiError`
itself, because turning exceptions into error responses is its whole job.

---

## 3. Status codes

Each code means one thing, so the app can branch on it without reading the message.

| Code | Used for | Reasoning |
| --- | --- | --- |
| **201** + `Location` | A reservation was created, or an identical earlier call is replayed | `Location` points at `/api/reservations/{id}`, the one place every reservation lives, whichever endpoint made it. A replay repeats the original 201 rather than a 200, so a retrying client sees exactly what it would have seen. |
| **400** | Input that is wrong in itself: missing or badly formatted fields, missing or non-UUID key, malformed JSON, a date or time already past | The client can fix it by changing the request. `fields` names the field, except for `MALFORMED_REQUEST` (the body isn't valid JSON at all). "In the past" is reported per field (`date` or `time`) like Bean Validation errors. |
| **404** | The table (in the URI or the body) doesn't exist; a reservation doesn't exist or was cancelled | A cancelled reservation answers 404 on the existing endpoints, exactly as before cancellation stopped erasing it. |
| **409** | `SLOT_UNAVAILABLE`: another confirmed reservation holds the table at that date and time | The request is valid but conflicts with the current state. This is the "table is taken" signal the business asked for, on **every** write path. |
| **422** | `PARTY_TOO_LARGE`, `IDEMPOTENCY_KEY_REUSED` | Well-formed, but can't be honoured as asked. Kept apart from 409 so that 409 only ever means "slot taken". A party of 8 at a 4-seat table would stay impossible even if the table were free. |

Every error the API itself raises has one shape, `ApiError`, with a stable `code`. The human-readable `message` can change wording;
`code` does not. Errors from Spring itself (405, 415, a 404 for a path that doesn't exist, an unexpected 500)
keep Spring's default body on purpose: a catch-all handler would turn them into 500s.

---

## 4. Reservation history

- **Cancel is a status change, not a delete.** `DELETE /api/reservations/{id}` still answers 204, but the
  reservation becomes `CANCELLED` and is kept. `ReservationRepository` has no delete method, so no code path can
  erase one.
- **Every change appends an event** (`CREATED`, `UPDATED`, `CANCELLED`) to an append-only log, holding the
  **complete** state before and after. Each event can be read on its own, without replaying earlier ones, which
  is what someone reconstructing a dispute needs. `GET /api/reservations/{id}/history` returns them in order,
  including for cancelled reservations.
- **Time comes from an injected `Clock`** in the restaurant's time zone, so the timestamps and the "not in the
  past" rule can be tested at a fixed moment.

Honest gaps:

- **Who** made a change is not recorded, because the API has no authentication. A real dispute may need it.
- The two reservations seeded at startup existed before history did, so their history starts empty until
  they change.
- History is in memory: **a restart erases it** (see section 7).

---

## 5. Existing endpoints

All ten existing endpoints keep their URIs, request and response shapes, and status codes for every normal
request. The 13 original tests run unmodified and pass. Only these edge cases changed, each for a business reason:

| Change | Reason |
| --- | --- |
| Legacy `POST`/`PUT` reservations return **409** on a taken slot | Otherwise the old endpoint could double-book a table the new one had sold. One rule, every writer. |
| `DELETE` reservation cancels instead of erasing | History must survive. The reservation still disappears from `GET` and list. |
| Malformed input returns the `ApiError` shape | Same 400 status; the body is now consistent with every other error. |
| OpenAPI documents the real codes (201, 204, 409, …) | It previously claimed 200 for create and delete. |

Deliberately **not** applied to the legacy endpoints: the capacity check (422) and the past-date check (400).
Adding them would change answers the current app relies on. The original tests also book for 2026-12-24, so a
past-date check there would make them fail from 19:30 on 24 December onwards. The new endpoint is where the stricter
rules live.

---

## 6. The coming waitlist

The waitlist's rules are **not yet known**. These are open questions for the business, not decisions:

- Does a diner wait for a specific table, or for any table that fits their party at a time?
- When a table frees up, is the first person booked automatically, or offered it for a limited time?
- How is that person told, and how long do they have to accept?

The design already gives a waitlist the hooks it needs, whatever those answers are:

| Hook | How a waitlist would use it |
| --- | --- |
| `TableSlot` is a value of its own | A waitlist entry queues for a slot (or for a date, time and party size), using the same definition of "slot". |
| Only `cancel()` and `update()` free a slot, both in `ReservationService` under the lock | The two places to check "is anyone waiting for this slot?", inside the same lock, so a freed slot can't be booked and promised at the same moment. |
| One definition of "free" (`BookingRules.isSlotFree`) | Shared by booking, availability and any future promotion logic. |
| 409 has a stable `code` | The app can react to `SLOT_UNAVAILABLE` by offering "join the waitlist". The error body could later carry a link to do so. |
| Enums for status and event type | They can gain values, such as new event types such as `WAITLIST_JOINED` and `PROMOTED`, so promotions appear in history and disputes stay reconstructable. |
| The idempotency mechanism | The same pattern serves `POST` waitlist entries, which face the same retry problem. `IdempotencyRecord` is typed to reservations today, so it would be generalised, not redesigned. |

A likely shape is a separate resource, for example `POST /api/waitlist-entries`. Nothing in the reservation
endpoints would have to change.

---

## 7. Decisions and assumptions

| Decision | Status | Consequence |
| --- | --- | --- |
| Keep the existing **in-memory** storage; no database | Agreed | The lab asks to extend the API, not rebuild it; the starter has no persistence layer, and adding one is a project of its own. **All data, history included, is lost on restart, and only one instance can run.** The repositories are the seam where a database would plug in. |
| A slot is the **exact start time**; no duration | Agreed | 19:00 and 19:30 on one table don't clash. Real seatings overlap, so a duration rule is a likely next requirement. |
| 409 on **every** write path | Agreed | Section 5. |
| Party larger than the table → **422** | Agreed | Section 3. |
| Past date or time → **400**; `guestName` and `phone` required | Agreed | Same fields as the existing request. |
| Idempotency keys **never expire** | Agreed | Section 1. |
| Restaurant time zone `Africa/Accra` | **Assumption, not confirmed** | Inferred from the seed data (Ghanaian names and phone numbers). It is one property, `restaurant.time-zone`, and should be confirmed with the business. |

### Known limitations

- Deleting a table doesn't touch its reservations, and isn't serialized with bookings: a booking arriving at
  the same moment as the table's deletion could still succeed.
- Reducing a table's seats doesn't re-check the parties already booked on it.
- Availability is advice, not a hold: a listed table can be taken a moment later, and reserving it then returns 409.

---

## 8. The improvement: `GET /api/availability`

`GET /api/availability?date=…&time=…&partySize=…` lists the tables that seat the party and are free at that
slot, smallest suitable table first.

It is not cosmetic: without it the app can only guess a table and learn from a 409 that it was wrong, which is
the exact "say clearly when a table is taken" frustration the business described, met *before* the diner
commits. Ordering by size offers a couple the two-seater first and the six-seater last, keeping it for the larger party
that will need it.

It uses the **same** `BookingRules.isSlotFree` check as booking, so the two can't disagree, and a test books every table it
offers to prove that (`everyTableItOffersCanActuallyBeReserved`).
