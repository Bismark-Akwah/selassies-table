package com.selassies.table.model;

import java.time.Instant;

// Reservation is immutable, so holding the before and after objects is a safe snapshot.
public record ReservationEvent(Long sequence, Long reservationId, ReservationEventType type, Instant occurredAt,
                               Reservation before, Reservation after) {
}
