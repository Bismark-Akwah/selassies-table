package com.selassies.table.exception;

/**
 * A field the service rejects for a reason Bean Validation can't check on its own, such as a date
 * that is valid but already past (that depends on the restaurant's clock). Mapped to 400 with field detail.
 */
public class InvalidFieldException extends RuntimeException {

    private final String field;

    public InvalidFieldException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() { return field; }
}
