package com.selassies.table.model;

import java.time.LocalDate;
import java.time.LocalTime;

// Exact start time, no duration: at most one confirmed reservation may hold a slot.
public record TableSlot(Long tableId, LocalDate date, LocalTime time) {
}
