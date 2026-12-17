package com.selassies.table.exception;

import java.util.UUID;

public class IdempotencyKeyReusedException extends RuntimeException {

    public IdempotencyKeyReusedException(UUID key) {
        super("Idempotency-Key " + key + " was already used for a different request; use a new key for a new booking");
    }
}
