package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// These requests change no data, so the context isn't reset between tests.
@SpringBootTest
@AutoConfigureMockMvc
class ErrorResponseApiTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String VALID_BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    private static String withField(String field, String rawJsonValue) {
        return VALID_BODY.replaceFirst("\"" + field + "\":(\"[^\"]*\"|\\d+)", "\"" + field + "\":" + rawJsonValue);
    }

    @Test
    void unknownResourceReturnsNotFoundCode() throws Exception {
        mockMvc.perform(get("/api/reservations/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Reservation 999 not found"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.fields").isEmpty());
    }

    @Test
    void beanValidationFailureReturnsValidationCode() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(withField("partySize", "0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.partySize").exists());
    }

    @Test
    void malformedJsonReturnsApiErrorWithoutFields() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":3,"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.message").value("Request body is missing or is not a valid JSON object"))
                .andExpect(jsonPath("$.fields").isEmpty());
    }

    @Test
    void missingBodyReturnsMalformedRequest() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void impossibleDateInBodyReportsTheField() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(withField("date", "\"2026-13-45\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.date").value("must be a date in yyyy-MM-dd format"));
    }

    @Test
    void impossibleTimeInBodyReportsTheField() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(withField("time", "\"25:99\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.time").value("must be a time in HH:mm format"));
    }

    @Test
    void textWhereANumberIsExpectedReportsTheField() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(withField("tableId", "\"three\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.tableId").value("must be a whole number"));
    }

    @Test
    void nullForARequiredNumberReportsTheField() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(withField("partySize", "null")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.partySize").value("must not be null"));
    }

    @Test
    void textForPartySizeReportsTheField() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(withField("partySize", "\"two\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.partySize").value("must be a whole number"));
    }

    @Test
    void missingPartySizeIsReportedWithEveryOtherMissingField() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableId\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.partySize").value("must not be null"))
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.fields.time").exists())
                .andExpect(jsonPath("$.fields.guestName").exists())
                .andExpect(jsonPath("$.fields.phone").exists());
    }

    @Test
    void missingPartySizeOnUpdateIsReportedAsMissing() throws Exception {
        mockMvc.perform(put("/api/reservations/1").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("\"partySize\":3,", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.partySize").value("must not be null"));
    }

    @Test
    void missingSeatsIsReportedWithEveryOtherMissingField() throws Exception {
        mockMvc.perform(post("/api/tables").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"area\":\"Garden\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.seats").value("must not be null"))
                .andExpect(jsonPath("$.fields.label").exists());
    }

    @Test
    void nonNumericPathIdReportsTheParameter() throws Exception {
        mockMvc.perform(get("/api/reservations/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.id").value("must be a whole number"));
        mockMvc.perform(get("/api/tables/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.id").value("must be a whole number"));
    }

    @Test
    void invalidDateQueryParameterReportsTheParameter() throws Exception {
        mockMvc.perform(get("/api/reservations").param("date", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.date").value("must be a date in yyyy-MM-dd format"));
    }

    @Test
    void frameworkStatusesAreNotSwallowed() throws Exception {
        mockMvc.perform(post("/api/reservations").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
        mockMvc.perform(patch("/api/reservations/1"))
                .andExpect(status().isMethodNotAllowed());
    }
}
