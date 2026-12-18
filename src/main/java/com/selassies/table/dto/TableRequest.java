package com.selassies.table.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record TableRequest(@NotBlank String label, @NotNull @Min(1) Integer seats, @NotBlank String area) {
}
