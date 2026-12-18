package com.selassies.table.mapper;

import com.selassies.table.dto.ReservationHistoryEntry;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReservationSnapshot;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationEvent;

public final class ReservationMapper {

    private ReservationMapper() {
    }

    public static ReservationResponse toResponse(Reservation r) {
        return new ReservationResponse(r.getId(), r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone());
    }

    public static ReservationHistoryEntry toHistoryEntry(ReservationEvent e) {
        return new ReservationHistoryEntry(e.sequence(), e.type(), e.occurredAt(),
                e.before() == null ? null : toSnapshot(e.before()), toSnapshot(e.after()));
    }

    public static ReservationSnapshot toSnapshot(Reservation r) {
        return new ReservationSnapshot(r.getTableId(), r.getDate(), r.getTime(), r.getPartySize(),
                r.getGuestName(), r.getPhone(), r.getStatus());
    }
}
