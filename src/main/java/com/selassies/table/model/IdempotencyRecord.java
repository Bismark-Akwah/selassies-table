package com.selassies.table.model;

import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;

import java.time.Instant;
import java.util.UUID;

/**
 * Remembers what one Idempotency-Key was used for and what the client was told, so a retry gets the
 * same answer. Only successful reservations are recorded: a failed attempt changed nothing, so running
 * it again is harmless. It stores the original response rather than re-reading the reservation, so a
 * retry gets exactly what the first call returned even if the reservation changed since.
 */
public record IdempotencyRecord(UUID key, Long tableId, ReserveTableRequest request,
                                ReservationResponse response, Instant createdAt) {

    /** Same request? Compares the parsed request (record equality), so JSON spacing or field order don't matter. */
    public boolean matches(Long tableId, ReserveTableRequest request) {
        return this.tableId.equals(tableId) && this.request.equals(request);
    }
}
