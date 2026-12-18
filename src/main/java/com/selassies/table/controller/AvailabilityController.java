package com.selassies.table.controller;

import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.AvailabilityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Tag(name = "Availability", description = "Which tables can still be booked.")
@RestController
@RequestMapping("/api/availability")
public class AvailabilityController {

    private final AvailabilityService service;

    public AvailabilityController(AvailabilityService service) { this.service = service; }

    @Operation(operationId = "listAvailableTables", summary = "Tables free for a party at a date and time",
            description = "Tables that seat the party and have no confirmed reservation at that date and exact "
                    + "start time, smallest suitable table first. The answer is advice, not a hold: a table can be "
                    + "booked by someone else a moment later, in which case reserving it returns 409.")
    @ApiResponse(responseCode = "200", description = "The bookable tables; empty when none fits")
    @ApiResponse(responseCode = "400", description = "A parameter is missing or invalid, or the date and time "
            + "are already past; `fields` says which (`VALIDATION_FAILED`)")
    @GetMapping
    public List<TableResponse> availableTables(
            @Parameter(description = "Date (yyyy-MM-dd)", example = "2026-12-24")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Start time (HH:mm)", example = "19:30")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime time,
            @Parameter(description = "Number of guests", example = "2")
            @RequestParam @Min(1) int partySize) {
        return service.availableTables(date, time, partySize);
    }
}
