package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// GET /api/availability: which tables can take this party at this slot, smallest suitable table first.
// "Now" is fixed at 2026-12-20 12:00. Tables: 1 seats 2, 2 and 3 seat 4, 4 seats 6.
@SpringBootTest
@AutoConfigureMockMvc
@Import(FixedClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AvailabilityApiTest {

    private static final String DATE = "2026-12-24";
    private static final String TIME = "19:30";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions availability(String date, String time, String partySize) throws Exception {
        var request = get("/api/availability");
        if (date != null) request.param("date", date);
        if (time != null) request.param("time", time);
        if (partySize != null) request.param("partySize", partySize);
        return mockMvc.perform(request);
    }

    private void reserve(int tableId, String time) throws Exception {
        mockMvc.perform(post("/api/tables/{id}/reservations", tableId)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"date":"%s","time":"%s","partySize":2,"guestName":"Efua Ansah","phone":"0550001111"}
                                """.formatted(DATE, time)))
                .andExpect(status().isCreated());
    }

    @Test
    void listsEveryTableThatFitsWhenNothingIsBooked() throws Exception {
        availability(DATE, TIME, "2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(1, 2, 3, 4)))
                .andExpect(jsonPath("$[0].label").value("T1"))
                .andExpect(jsonPath("$[0].seats").value(2));
    }

    @Test
    void leavesOutTablesTooSmallForTheParty() throws Exception {
        availability(DATE, TIME, "5").andExpect(jsonPath("$[*].id", contains(4)));
    }

    @Test
    void offersTheSmallestSuitableTableFirst() throws Exception {
        mockMvc.perform(post("/api/tables").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"T5\",\"seats\":3,\"area\":\"Bar\"}"))
                .andExpect(status().isCreated());                     // table 5, seats 3

        availability(DATE, TIME, "3").andExpect(jsonPath("$[*].id", contains(5, 2, 3, 4)));
    }

    @Test
    void leavesOutTablesAlreadyReservedForThatSlot() throws Exception {
        reserve(3, TIME);

        availability(DATE, TIME, "2").andExpect(jsonPath("$[*].id", contains(1, 2, 4)));
    }

    @Test
    void aBookingAtAnotherTimeDoesNotBlockTheSlot() throws Exception {
        reserve(3, "19:00");

        availability(DATE, TIME, "2").andExpect(jsonPath("$[*].id", contains(1, 2, 3, 4)));
    }

    @Test
    void aCancelledBookingFreesTheTableAgain() throws Exception {
        reserve(3, TIME);                                             // reservation 3
        mockMvc.perform(delete("/api/reservations/3")).andExpect(status().isNoContent());

        availability(DATE, TIME, "2").andExpect(jsonPath("$[*].id", contains(1, 2, 3, 4)));
    }

    @Test
    void returnsAnEmptyListWhenNoTableFits() throws Exception {
        availability(DATE, TIME, "7")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void everyTableItOffersCanActuallyBeReserved() throws Exception {
        reserve(2, TIME);
        List<Integer> offered = List.of(1, 3, 4);
        availability(DATE, TIME, "2").andExpect(jsonPath("$[*].id", contains(offered.toArray())));

        for (int tableId : offered) {
            reserve(tableId, TIME);                                   // each one returns 201
        }
        availability(DATE, TIME, "2").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aSlotInThePastIsRejected() throws Exception {
        availability("2026-12-19", TIME, "2")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.date").value("must not be in the past"));
    }

    @Test
    void aMissingParameterIsRejected() throws Exception {
        availability(DATE, TIME, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.partySize").value("is required"));
    }

    @Test
    void anInvalidParameterIsRejected() throws Exception {
        availability(DATE, "7pm", "2")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.time").value("must be a time in HH:mm format"));
    }

    @Test
    void aPartySizeBelowOneIsRejected() throws Exception {
        availability(DATE, TIME, "0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.partySize").exists());
    }
}
