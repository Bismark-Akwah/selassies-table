package com.selassies.table.dto;

// replayed is true when the response repeats an earlier result for the same Idempotency-Key; the controller
// then adds the Idempotent-Replayed: true header.
public record ReservationOutcome(ReservationResponse reservation, boolean replayed) {
}
