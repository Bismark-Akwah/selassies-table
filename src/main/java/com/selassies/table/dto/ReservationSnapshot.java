package com.selassies.table.dto;

import com.selassies.table.model.ReservationStatus;

import java.time.LocalDate;
import java.time.LocalTime;

public record ReservationSnapshot(Long tableId, LocalDate date, LocalTime time, int partySize,
                                  String guestName, String phone, ReservationStatus status) {
}
