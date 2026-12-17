package com.selassies.table.controller;

import com.selassies.table.dto.ReservationOutcome;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.service.ReservationService;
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

// The reserve-a-table feature: a diner picks a table (the URI), a date, time and party size (the body).
// Retry-safe through the required Idempotency-Key header. All rules live in ReservationService.
@RestController
@RequestMapping("/api/tables/{tableId}/reservations")
public class TableReservationController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final ReservationService service;

    public TableReservationController(ReservationService service) { this.service = service; }

    @PostMapping
    public ResponseEntity<ReservationResponse> reserve(@PathVariable Long tableId,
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
