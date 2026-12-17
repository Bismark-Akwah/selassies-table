package com.selassies.table.dto;

import java.time.Instant;
import java.util.Map;

/**
 * The single error body returned by every endpoint.
 *
 * @param fields field or parameter name to what is wrong with it; empty when the error is not about specific input
 */
public record ApiError(Instant timestamp, int status, String error, ErrorCode code, String message,
                       Map<String, String> fields) {
}
