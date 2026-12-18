package com.selassies.table.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record TableRequest(@NotBlank String label, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Min(1) int seats, @NotBlank String area) {
}
