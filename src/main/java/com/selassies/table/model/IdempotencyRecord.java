package com.selassies.table.model;

import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;

import java.time.Instant;
import java.util.UUID;

// Only successful reservations are recorded. The original response is stored, so a retry gets exactly
// what the first call returned even if the reservation changed since.
public record IdempotencyRecord(UUID key, Long tableId, ReserveTableRequest request,
                                ReservationResponse response, Instant createdAt) {

    public boolean matches(Long tableId, ReserveTableRequest request) {
        return this.tableId.equals(tableId) && this.request.equals(request);
    }
}
