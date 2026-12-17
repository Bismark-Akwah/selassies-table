package com.selassies.table.controller;

import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.ReservationService;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

// Lets the booking app offer only tables that can actually be booked, instead of finding out from a 409.
@RestController
@RequestMapping("/api/availability")
public class AvailabilityController {

    private final ReservationService service;

    public AvailabilityController(ReservationService service) { this.service = service; }

    // Spring validates @Min on these parameters itself (built-in method validation) and reports a
    // failure as HandlerMethodValidationException, which the global handler turns into a 400.
    @GetMapping
    public List<TableResponse> availableTables(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime time,
            @RequestParam @Min(1) int partySize) {
        return service.availableTables(date, time, partySize);
    }
}
