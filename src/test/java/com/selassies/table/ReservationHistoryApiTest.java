package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Reservation history: every create, update and cancel is recorded and can be read back,
// including for cancelled reservations that the existing endpoints no longer show.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationHistoryApiTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @Test
    void creatingRecordsACreatedEvent() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("CREATED"))
                .andExpect(jsonPath("$[0].occurredAt").exists())
                .andExpect(jsonPath("$[0].before").value(nullValue()))
                .andExpect(jsonPath("$[0].after.guestName").value("Yaa Boateng"))
                .andExpect(jsonPath("$[0].after.status").value("CONFIRMED"));
    }

    @Test
    void updatingRecordsTheStateBeforeAndAfter() throws Exception {
        mockMvc.perform(put("/api/reservations/2").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/reservations/2/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("UPDATED"))
                .andExpect(jsonPath("$[0].before.guestName").value("Kofi Mensah"))
                .andExpect(jsonPath("$[0].before.tableId").value(1))
                .andExpect(jsonPath("$[0].after.guestName").value("Yaa Boateng"))
                .andExpect(jsonPath("$[0].after.tableId").value(3));
    }

    @Test
    void deletingCancelsAndKeepsTheReservationInHistory() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/reservations/1")).andExpect(status().isNotFound());

        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("CANCELLED"))
                .andExpect(jsonPath("$[0].before.status").value("CONFIRMED"))
                .andExpect(jsonPath("$[0].after.status").value("CANCELLED"))
                .andExpect(jsonPath("$[0].after.guestName").value("Ama Owusu"));
    }

    @Test
    void cancelledReservationsDisappearFromTheLists() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/reservations"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(2));
        mockMvc.perform(get("/api/reservations").param("date", "2026-12-12"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void aCancelledReservationCannotBeChangedOrCancelledAgain() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        mockMvc.perform(put("/api/reservations/1").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNotFound());

        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void historyListsTheWholeLifecycleInOrder() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(BODY));
        mockMvc.perform(put("/api/reservations/3").contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("\"partySize\":3", "\"partySize\":4")));
        mockMvc.perform(delete("/api/reservations/3"));

        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].type").value("CREATED"))
                .andExpect(jsonPath("$[1].type").value("UPDATED"))
                .andExpect(jsonPath("$[1].before.partySize").value(3))
                .andExpect(jsonPath("$[1].after.partySize").value(4))
                .andExpect(jsonPath("$[2].type").value("CANCELLED"));
    }

    @Test
    void untouchedSeedReservationHasAnEmptyHistory() throws Exception {
        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void historyOfAnUnknownReservationIsNotFound() throws Exception {
        mockMvc.perform(get("/api/reservations/999/history"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
