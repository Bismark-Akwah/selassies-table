package com.selassies.table.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Body of {@code POST /api/tables/{tableId}/reservations}. The table comes from the URI, not the body.
 * {@code partySize} is an {@code Integer}, not an {@code int}, so a missing value is reported as missing
 * instead of silently becoming 0. As a record it has value equality, which is how a retried request is
 * recognised as the same request.
 */
public record ReserveTableRequest(
        @NotNull LocalDate date,
        @NotNull LocalTime time,
        @NotNull @Min(1) Integer partySize,
        @NotBlank String guestName,
        @NotBlank String phone) {
}
