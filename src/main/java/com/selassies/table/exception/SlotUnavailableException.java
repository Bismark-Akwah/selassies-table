package com.selassies.table.exception;

import com.selassies.table.model.TableSlot;

public class SlotUnavailableException extends RuntimeException {

    public SlotUnavailableException(TableSlot slot) {
        super("Table " + slot.tableId() + " is already reserved on " + slot.date() + " at " + slot.time());
    }
}
