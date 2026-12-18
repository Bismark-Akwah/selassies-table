package com.selassies.table.config;

import com.selassies.table.dto.ApiError;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI reservationsApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Selassie's Table Reservations API")
                        .version("1.1.0")
                        .description("""
                                Tables, reservations and the retry-safe reserve-a-table feature.

                                Make new bookings with `POST /api/tables/{tableId}/reservations` and an \
                                `Idempotency-Key` header: sending the same request again never creates a second \
                                reservation. Every error the API raises has the `ApiError` shape with a stable `code`."""))
                // A relative server URL keeps the published spec the same wherever the API runs.
                .servers(List.of(new Server().url("/")));
    }

    // Every error GlobalExceptionHandler produces uses ApiError, so every 4xx/5xx response documented in
    // the spec points to it. Declaring this once keeps the spec and the handler from drifting apart.
    @Bean
    public OpenApiCustomizer errorResponsesUseApiError() {
        return openApi -> {
            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            ModelConverters.getInstance().read(ApiError.class).forEach(openApi.getComponents()::addSchemas);

            Content errorContent = new Content().addMediaType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE,
                    new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiError")));
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation ->
                    operation.getResponses().forEach((code, response) -> {
                        if (code.startsWith("4") || code.startsWith("5")) {
                            response.setContent(errorContent);
                        }
                    })));
        };
    }
}
