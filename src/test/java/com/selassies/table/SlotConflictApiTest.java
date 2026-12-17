package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// At most one confirmed reservation per slot (table + date + exact start time), on every write path.
// Seed data: reservation 1 holds table 2 on 2026-12-12 at 19:00; reservation 2 holds table 1 at 20:00.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class SlotConflictApiTest {

    @Autowired
    private MockMvc mockMvc;

    private static String body(int tableId, String time, int partySize) {
        return """
                {"tableId":%d,"date":"2026-12-12","time":"%s","partySize":%d,
                 "guestName":"Esi Asante","phone":"0241112222"}
                """.formatted(tableId, time, partySize);
    }

    @Test
    void bookingATakenSlotIsRejectedWithConflict() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(body(2, "19:00", 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Table 2 is already reserved on 2026-12-12 at 19:00"));

        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void aRetriedRequestDoesNotCreateASecondReservation() throws Exception {
        String request = body(3, "18:00", 2);
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void aDifferentStartTimeOnTheSameTableIsAllowed() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(body(2, "19:30", 2)))
                .andExpect(status().isCreated());
    }

    @Test
    void theSameTimeOnADifferentTableIsAllowed() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(body(3, "19:00", 2)))
                .andExpect(status().isCreated());
    }

    @Test
    void movingAReservationOntoATakenSlotIsRejectedAndChangesNothing() throws Exception {
        mockMvc.perform(put("/api/reservations/2").contentType(MediaType.APPLICATION_JSON).content(body(2, "19:00", 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"));

        mockMvc.perform(get("/api/reservations/2"))
                .andExpect(jsonPath("$.tableId").value(1))
                .andExpect(jsonPath("$.time").value("20:00:00"));
        mockMvc.perform(get("/api/reservations/2/history")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void updatingAReservationWithoutMovingItIsAllowed() throws Exception {
        mockMvc.perform(put("/api/reservations/1").contentType(MediaType.APPLICATION_JSON).content(body(2, "19:00", 3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partySize").value(3));
    }

    @Test
    void cancellingFreesTheSlot() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(body(2, "19:00", 2)))
                .andExpect(status().isCreated());
    }
}
