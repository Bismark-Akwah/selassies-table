package com.selassies.table.dto;

/**
 * What the service returns for a reserve request: the reservation, and whether this call created it
 * or replayed the result of an earlier call with the same idempotency key.
 */
public record ReservationOutcome(ReservationResponse reservation, boolean replayed) {
}
