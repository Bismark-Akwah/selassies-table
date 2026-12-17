package com.selassies.table.model;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * What a reservation occupies: one table, on one date, at one exact start time.
 * At most one confirmed reservation may hold a slot. The coming waitlist queues for a slot too.
 */
public record TableSlot(Long tableId, LocalDate date, LocalTime time) {
}
