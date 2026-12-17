package com.selassies.table.dto;

/**
 * Stable, machine-readable reason carried by every {@link ApiError}.
 * Clients branch on this; the human-readable message may change wording.
 */
public enum ErrorCode {
    /** The input was understood but one or more fields or parameters are invalid. See {@code fields}. */
    VALIDATION_FAILED,
    /** The request body is missing or could not be parsed as a JSON object. */
    MALFORMED_REQUEST,
    /** The requested resource, or one it refers to, does not exist. */
    NOT_FOUND,
    /** The table is already reserved at that date and time by another confirmed reservation. */
    SLOT_UNAVAILABLE,
    /** The Idempotency-Key was already used for a different request. Use a new key for a new booking. */
    IDEMPOTENCY_KEY_REUSED,
    /** The party has more people than the chosen table seats. */
    PARTY_TOO_LARGE
}
