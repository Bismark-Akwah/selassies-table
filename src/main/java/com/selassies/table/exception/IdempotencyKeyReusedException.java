package com.selassies.table.exception;

import java.util.UUID;

/**
 * Thrown when an Idempotency-Key that already belongs to one request arrives with a different request.
 * Mapped to 422: replaying the old result or creating a new reservation would both be wrong.
 */
public class IdempotencyKeyReusedException extends RuntimeException {

    public IdempotencyKeyReusedException(UUID key) {
        super("Idempotency-Key " + key + " was already used for a different request; use a new key for a new booking");
    }
}
