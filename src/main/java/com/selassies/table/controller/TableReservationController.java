package com.selassies.table.controller;

import com.selassies.table.dto.ReservationOutcome;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@Tag(name = "Reserve a table", description = "Retry-safe booking. Use this for new bookings.")
@RestController
@RequestMapping("/api/tables/{tableId}/reservations")
public class TableReservationController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final ReservationService service;

    public TableReservationController(ReservationService service) { this.service = service; }

    @Operation(operationId = "reserveTable", summary = "Reserve a table (retry-safe)",
            description = """
                    Books the table for one date and exact start time. At most one confirmed reservation can hold a \
                    table at a date and time.

                    **Retries.** Generate one UUID per booking attempt, send it as `Idempotency-Key`, and send the \
                    same key on every retry of that attempt (for example after a timeout).
                    - Same key and same request as an earlier successful call: the original `201` response is \
                    returned again with header `Idempotent-Replayed: true`; no second reservation is created. This \
                    holds even if the reservation was cancelled since.
                    - Same key with a different request (another table, date, time, party size, guest name or phone): `422` \
                    `IDEMPOTENCY_KEY_REUSED`. Use a new key for a new booking.
                    - A call that failed (400, 404, 409, 422) is not remembered, so retrying it with the same key \
                    is evaluated afresh.
                    - Simultaneous calls with the same key are handled one after another: if the first succeeds, the others replay it.

                    After the header and body are validated, checks run in this order: key, table exists, party fits, not in \
                    the past, slot free.""")
    @ApiResponse(responseCode = "201", description = "Reservation created, or an earlier identical call replayed",
            headers = {
                    @Header(name = "Location", description = "URI of the reservation, under /api/reservations",
                            schema = @Schema(type = "string", format = "uri")),
                    @Header(name = IDEMPOTENT_REPLAYED, description = "Present and `true` when this is the replayed "
                            + "result of an earlier call with the same key", schema = @Schema(type = "boolean"))})
    @ApiResponse(responseCode = "400", description = "Invalid input, with `fields` saying which, including a missing "
            + "or non-UUID `Idempotency-Key` and a date or time already past (`VALIDATION_FAILED`); or a body that "
            + "is not valid JSON (`MALFORMED_REQUEST`)")
    @ApiResponse(responseCode = "404", description = "The table does not exist (`NOT_FOUND`)")
    @ApiResponse(responseCode = "409", description = "Another confirmed reservation holds this table, date and time (`SLOT_UNAVAILABLE`)")
    @ApiResponse(responseCode = "422", description = "The key was already used for a different request "
            + "(`IDEMPOTENCY_KEY_REUSED`), or the party has more people than the table seats (`PARTY_TOO_LARGE`)")
    @PostMapping
    public ResponseEntity<ReservationResponse> reserve(
            @Parameter(description = "The table to reserve", example = "3") @PathVariable Long tableId,
            @Parameter(description = "A UUID generated once per booking attempt and resent unchanged on every retry",
                    example = "6f1c0a3e-8d2b-4c55-9a77-1f0e2b3c4d5e")
            @RequestHeader(IDEMPOTENCY_KEY) UUID idempotencyKey,
            @Valid @RequestBody ReserveTableRequest request) {
        ReservationOutcome outcome = service.reserve(tableId, idempotencyKey, request);

        // The reservation lives at its canonical URI, where the existing endpoints can read and change it.
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/reservations/{id}").buildAndExpand(outcome.reservation().id()).toUri();
        ResponseEntity.BodyBuilder response = ResponseEntity.created(location);
        if (outcome.replayed()) {
            response.header(IDEMPOTENT_REPLAYED, "true");
        }
        return response.body(outcome.reservation());
    }
}
