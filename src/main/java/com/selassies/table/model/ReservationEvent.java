package com.selassies.table.model;

import java.time.Instant;

/**
 * One recorded change to a reservation. Each event holds the full state before and after the change,
 * so it can be read on its own without replaying earlier events. {@link Reservation} is immutable,
 * so keeping references here is a safe snapshot.
 *
 * @param sequence assigned by the repository when the event is appended; orders all events
 * @param before   the reservation before the change; {@code null} for {@link ReservationEventType#CREATED}
 * @param after    the reservation after the change
 */
public record ReservationEvent(Long sequence, Long reservationId, ReservationEventType type, Instant occurredAt,
                               Reservation before, Reservation after) {
}
