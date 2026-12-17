package com.selassies.table.exception;

import com.selassies.table.model.TableSlot;

/** Thrown when a slot is already held by another confirmed reservation. Mapped to 409 Conflict. */
public class SlotUnavailableException extends RuntimeException {

    public SlotUnavailableException(TableSlot slot) {
        super("Table " + slot.tableId() + " is already reserved on " + slot.date() + " at " + slot.time());
    }
}
