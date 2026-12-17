package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiContractTest {

    private static final Path COMMITTED_SPEC = Path.of("docs", "openapi.yaml");
    private static final String API_ERROR = "#/components/schemas/ApiError";
    private static final String RESERVE = "$.paths['/api/tables/{tableId}/reservations'].post";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void describesTheApi() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Selassie's Table Reservations API"));
    }

    @Test
    void documentsTheReserveEndpointWithEveryOutcome() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(RESERVE + ".responses.keys()", hasItems("201", "400", "404", "409", "422")))
                .andExpect(jsonPath(RESERVE + ".responses['201'].headers.Location").exists())
                .andExpect(jsonPath(RESERVE + ".responses['201'].headers.Idempotent-Replayed").exists())
                .andExpect(jsonPath(RESERVE + ".responses['201'].content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ReservationResponse"))
                .andExpect(jsonPath(RESERVE + ".responses['409'].content['application/json'].schema['$ref']").value(API_ERROR))
                .andExpect(jsonPath(RESERVE + ".responses['422'].content['application/json'].schema['$ref']").value(API_ERROR))
                .andExpect(jsonPath(RESERVE + ".parameters[?(@.name == 'Idempotency-Key')].in").value("header"))
                .andExpect(jsonPath(RESERVE + ".parameters[?(@.name == 'Idempotency-Key')].required").value(true))
                .andExpect(jsonPath(RESERVE + ".parameters[?(@.name == 'Idempotency-Key')].schema.format").value("uuid"));
    }

    @Test
    void documentsTheRealStatusCodesOfTheExistingEndpoints() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/reservations'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/reservations'].post.responses['200']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/reservations'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/reservations/{id}'].put.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/reservations/{id}'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/reservations/{id}'].delete.responses['200']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/tables'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/tables/{id}'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/reservations/{id}/history'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/availability'].get.responses['200']").exists());
    }

    @Test
    void everyErrorResponseUsesTheApiErrorSchema() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/reservations/{id}'].get.responses['404'].content['application/json'].schema['$ref']")
                        .value(API_ERROR))
                .andExpect(jsonPath("$.paths['/api/tables'].post.responses['400'].content['application/json'].schema['$ref']")
                        .value(API_ERROR))
                .andExpect(jsonPath("$.components.schemas.ApiError.properties.code.enum",
                        hasItems("VALIDATION_FAILED", "MALFORMED_REQUEST", "NOT_FOUND", "SLOT_UNAVAILABLE",
                                "IDEMPOTENCY_KEY_REUSED", "PARTY_TOO_LARGE")));
    }

    // To regenerate after an intentional API change: mvn test -Dtest=OpenApiContractTest -Dopenapi.update=true
    @Test
    void committedSpecMatchesWhatTheApplicationGenerates() throws Exception {
        String generated = mockMvc.perform(get("/v3/api-docs.yaml")).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);

        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(COMMITTED_SPEC.getParent());
            Files.writeString(COMMITTED_SPEC, generated, StandardCharsets.UTF_8);
        }

        assertThat(COMMITTED_SPEC).as("docs/openapi.yaml exists").exists();
        String committed = Files.readString(COMMITTED_SPEC, StandardCharsets.UTF_8);
        assertThat(normalize(committed))
                .as("docs/openapi.yaml is out of date; regenerate it with -Dopenapi.update=true")
                .isEqualTo(normalize(generated));
    }

    // Git on Windows may check the file out with CRLF line endings; the content is what matters.
    private static String normalize(String yaml) {
        return yaml.replace("\r\n", "\n").strip();
    }
}
