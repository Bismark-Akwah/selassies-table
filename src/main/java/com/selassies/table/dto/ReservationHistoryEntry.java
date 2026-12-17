package com.selassies.table.dto;

import com.selassies.table.model.ReservationEventType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

public record ReservationHistoryEntry(
        @Schema(description = "Orders all recorded changes; higher is later") long sequence,
        ReservationEventType type,
        Instant occurredAt,
        // Not marked nullable: swagger's OpenAPI 3.1 output for nullable next to a $ref accepts no value.
        @Schema(description = "State before the change; null for a CREATED event")
        ReservationSnapshot before,
        @Schema(description = "State after the change") ReservationSnapshot after) {
}
