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

import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// POST /api/tables/{tableId}/reservations, following docs/API-DESIGN.md.
// "Now" is fixed at 2026-12-20 12:00 (FixedClockConfig). Tables: 1 seats 2, 2 and 3 seat 4, 4 seats 6.
@SpringBootTest
@AutoConfigureMockMvc
@Import(FixedClockConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReserveTableApiTest {

    private static final String KEY = "Idempotency-Key";

    @Autowired
    private MockMvc mockMvc;

    private static String body(String date, String time, int partySize) {
        return """
                {"date":"%s","time":"%s","partySize":%d,"guestName":"Yaa Boateng","phone":"0209988776"}
                """.formatted(date, time, partySize);
    }

    private static final String BODY = body("2026-12-24", "19:30", 3);

    private ResultActions reserve(int tableId, String key, String body) throws Exception {
        var request = post("/api/tables/{tableId}/reservations", tableId)
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) {
            request.header(KEY, key);
        }
        return mockMvc.perform(request);
    }

    private static String newKey() { return UUID.randomUUID().toString(); }

    // --- happy path -------------------------------------------------------------------------------

    @Test
    void reservesATable() throws Exception {
        reserve(3, newKey(), BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/reservations/3")))
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.tableId").value(3))
                .andExpect(jsonPath("$.partySize").value(3))
                .andExpect(jsonPath("$.guestName").value("Yaa Boateng"));

        // The created reservation is an ordinary reservation for the existing endpoints and history.
        mockMvc.perform(get("/api/reservations/3")).andExpect(status().isOk());
        mockMvc.perform(get("/api/reservations/3/history")).andExpect(jsonPath("$[0].type").value("CREATED"));
    }

    @Test
    void aPartyExactlyFillingTheTableFits() throws Exception {
        reserve(1, newKey(), body("2026-12-24", "19:30", 2)).andExpect(status().isCreated());
    }

    @Test
    void laterTodayIsAccepted() throws Exception {
        reserve(3, newKey(), body("2026-12-20", "12:30", 2)).andExpect(status().isCreated());
    }

    // --- sending the same request twice -----------------------------------------------------------

    @Test
    void aRetryWithTheSameKeyReplaysTheOriginalResultAndCreatesNothing() throws Exception {
        String key = newKey();
        reserve(3, key, BODY).andExpect(status().isCreated());

        reserve(3, key, BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(header().string("Location", endsWith("/api/reservations/3")))
                .andExpect(jsonPath("$.id").value(3));

        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(3));
        mockMvc.perform(get("/api/reservations/3/history")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void reusingAKeyForADifferentRequestIsRejected() throws Exception {
        String key = newKey();
        reserve(3, key, BODY).andExpect(status().isCreated());

        reserve(3, key, body("2026-12-24", "19:30", 4))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        reserve(2, key, BODY)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void aSecondDinerWithADifferentKeyGetsAConflict() throws Exception {
        reserve(3, newKey(), BODY).andExpect(status().isCreated());

        reserve(3, newKey(), BODY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"));
    }

    @Test
    void aSlotHeldThroughTheExistingEndpointIsAlsoAConflict() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":2,
                         "guestName":"Kwame Ofori","phone":"0277000000"}
                        """))
                .andExpect(status().isCreated());

        reserve(3, newKey(), BODY).andExpect(status().isConflict());
    }

    @Test
    void aFailedAttemptIsNotRememberedSoTheSameKeyCanSucceedLater() throws Exception {
        String key = newKey();
        reserve(3, newKey(), BODY).andExpect(status().isCreated());       // someone else holds the slot (id 3)
        reserve(3, key, BODY).andExpect(status().isConflict());           // our attempt fails

        mockMvc.perform(delete("/api/reservations/3")).andExpect(status().isNoContent());

        reserve(3, key, BODY)                                             // same key, slot now free
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.id").value(4));
    }

    @Test
    void aRetryAfterCancellationReplaysAndDoesNotRebook() throws Exception {
        String key = newKey();
        reserve(3, key, BODY).andExpect(status().isCreated());
        mockMvc.perform(delete("/api/reservations/3")).andExpect(status().isNoContent());

        reserve(3, key, BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(3));

        mockMvc.perform(get("/api/reservations/3")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(2));
    }

    // --- error paths ------------------------------------------------------------------------------

    @Test
    void anUnknownTableIsNotFound() throws Exception {
        reserve(99, newKey(), BODY)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Table 99 not found"));
    }

    @Test
    void aPartyTooLargeForTheTableIsRejected() throws Exception {
        reserve(1, newKey(), body("2026-12-24", "19:30", 3))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PARTY_TOO_LARGE"))
                .andExpect(jsonPath("$.fields.partySize").value("must not exceed the table's 2 seats"));
    }

    @Test
    void aDateInThePastIsRejected() throws Exception {
        reserve(3, newKey(), body("2026-12-19", "19:30", 2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.date").value("must not be in the past"));
    }

    @Test
    void anEarlierTimeTodayIsRejected() throws Exception {
        reserve(3, newKey(), body("2026-12-20", "11:00", 2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.time").value("must be later than the current time"));
    }

    @Test
    void aMissingIdempotencyKeyIsRejected() throws Exception {
        reserve(3, null, BODY)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields['Idempotency-Key']").value("is required"));
    }

    @Test
    void anIdempotencyKeyThatIsNotAUuidIsRejected() throws Exception {
        reserve(3, "retry-1", BODY)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['Idempotency-Key']").value("must be a UUID"));
    }

    @Test
    void anInvalidBodyIsRejectedWithFieldDetail() throws Exception {
        reserve(3, newKey(), "{\"partySize\":0,\"guestName\":\"\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.fields.time").exists())
                .andExpect(jsonPath("$.fields.partySize").exists())
                .andExpect(jsonPath("$.fields.guestName").exists())
                .andExpect(jsonPath("$.fields.phone").exists());
    }

    @Test
    void aMissingPartySizeIsReportedRatherThanDefaulted() throws Exception {
        reserve(3, newKey(), "{\"date\":\"2026-12-24\",\"time\":\"19:30\",\"guestName\":\"Y\",\"phone\":\"0\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.partySize").exists());
    }
}
