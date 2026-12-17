package com.selassies.table.dto;

import java.time.Instant;
import java.util.Map;

public record ApiError(Instant timestamp, int status, String error, ErrorCode code, String message,
                       Map<String, String> fields) {
}
