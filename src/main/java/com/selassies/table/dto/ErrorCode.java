package com.selassies.table.dto;

public enum ErrorCode {
    VALIDATION_FAILED,
    MALFORMED_REQUEST,
    NOT_FOUND,
    SLOT_UNAVAILABLE,
    IDEMPOTENCY_KEY_REUSED,
    PARTY_TOO_LARGE
}
