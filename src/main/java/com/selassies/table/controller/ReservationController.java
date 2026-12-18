package com.selassies.table.controller;

import com.selassies.table.dto.ReservationHistoryEntry;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@Tag(name = "Reservations", description = "The existing reservation endpoints the booking app uses. "
        + "Every reservation, however it was made, is read and changed here.")
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService service;

    public ReservationController(ReservationService service) { this.service = service; }

    @Operation(operationId = "listReservations", summary = "List confirmed reservations",
            description = "Cancelled reservations are not listed; their records stay available through the history endpoint.")
    @ApiResponse(responseCode = "200", description = "The confirmed reservations, by id")
    @ApiResponse(responseCode = "400", description = "`date` is not a yyyy-MM-dd date")
    @GetMapping
    public List<ReservationResponse> list(
            @Parameter(description = "Only reservations on this date (yyyy-MM-dd)", example = "2026-12-24")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.list(date);
    }

    @Operation(operationId = "getReservation", summary = "Fetch one reservation")
    @ApiResponse(responseCode = "200", description = "The reservation")
    @ApiResponse(responseCode = "400", description = "`id` is not a number")
    @ApiResponse(responseCode = "404", description = "No such reservation, or it was cancelled (`NOT_FOUND`)")
    @GetMapping("/{id}")
    public ReservationResponse get(@PathVariable Long id) { return service.get(id); }

    @Operation(operationId = "createReservation", summary = "Make a reservation (not retry-safe)",
            description = "Kept for the existing booking app. It takes no Idempotency-Key, so if a client retries "
                    + "after a timeout and the first attempt succeeded, the retry gets 409 rather than the original "
                    + "result. New clients should use `POST /api/tables/{tableId}/reservations`.")
    @ApiResponse(responseCode = "201", description = "Reservation created",
            headers = @Header(name = "Location", description = "URI of the new reservation",
                    schema = @Schema(type = "string", format = "uri")))
    @ApiResponse(responseCode = "400", description = "Invalid input, with `fields` saying which (`VALIDATION_FAILED`), "
            + "or a body that is not valid JSON (`MALFORMED_REQUEST`)")
    @ApiResponse(responseCode = "404", description = "The table does not exist (`NOT_FOUND`)")
    @ApiResponse(responseCode = "409", description = "Another confirmed reservation holds this table, date and time (`SLOT_UNAVAILABLE`)")
    @PostMapping
    public ResponseEntity<ReservationResponse> create(@Valid @RequestBody ReservationRequest request) {
        ReservationResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(operationId = "updateReservation", summary = "Change a reservation",
            description = "Replaces the reservation's details. The previous details are kept in its history.")
    @ApiResponse(responseCode = "200", description = "The updated reservation")
    @ApiResponse(responseCode = "400", description = "Invalid input, with `fields` saying which (`VALIDATION_FAILED`), "
            + "or a body that is not valid JSON (`MALFORMED_REQUEST`)")
    @ApiResponse(responseCode = "404", description = "No such reservation (or it was cancelled), or no such table (`NOT_FOUND`)")
    @ApiResponse(responseCode = "409", description = "Another confirmed reservation holds the new table, date and time (`SLOT_UNAVAILABLE`)")
    @PutMapping("/{id}")
    public ReservationResponse update(@PathVariable Long id, @Valid @RequestBody ReservationRequest request) {
        return service.update(id, request);
    }

    @Operation(operationId = "cancelReservation", summary = "Cancel a reservation",
            description = "Frees the table for that slot. The reservation is not erased: it no longer appears in "
                    + "the endpoints above, but its record stays available through the history endpoint.")
    @ApiResponse(responseCode = "204", description = "Reservation cancelled")
    @ApiResponse(responseCode = "400", description = "`id` is not a number")
    @ApiResponse(responseCode = "404", description = "No such reservation, or it was already cancelled (`NOT_FOUND`)")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.cancel(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "getReservationHistory", summary = "Reservation history",
            description = "Every recorded change to the reservation, oldest first, each with the full state before "
                    + "and after. Works for cancelled reservations too, so a disputed booking can be reconstructed. "
                    + "Reservations that existed before history was recorded and have not changed since have an empty history.")
    @ApiResponse(responseCode = "200", description = "The recorded changes, oldest first")
    @ApiResponse(responseCode = "400", description = "`id` is not a number")
    @ApiResponse(responseCode = "404", description = "No reservation with this id was ever made (`NOT_FOUND`)")
    @GetMapping("/{id}/history")
    public List<ReservationHistoryEntry> history(@PathVariable Long id) { return service.history(id); }
}
