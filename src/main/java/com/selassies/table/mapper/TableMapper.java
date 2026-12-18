package com.selassies.table.mapper;

import com.selassies.table.dto.TableResponse;
import com.selassies.table.model.DiningTable;

public final class TableMapper {

    private TableMapper() {
    }

    public static TableResponse toResponse(DiningTable t) {
        return new TableResponse(t.getId(), t.getLabel(), t.getSeats(), t.getArea());
    }
}
