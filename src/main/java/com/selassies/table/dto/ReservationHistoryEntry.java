package com.selassies.table.dto;

import com.selassies.table.model.ReservationEventType;

import java.time.Instant;

/**
 * One change in a reservation's history.
 *
 * @param before the state before the change; {@code null} when the reservation was created
 * @param after  the state after the change
 */
public record ReservationHistoryEntry(long sequence, ReservationEventType type, Instant occurredAt,
                                      ReservationSnapshot before, ReservationSnapshot after) {
}
