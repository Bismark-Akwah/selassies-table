package com.selassies.table.model;

import java.time.LocalDate;
import java.time.LocalTime;

public class Reservation {
    private final Long id;
    private final Long tableId;
    private final LocalDate date;
    private final LocalTime time;
    private final int partySize;
    private final String guestName;
    private final String phone;
    private final ReservationStatus status;

    public Reservation(Long id, Long tableId, LocalDate date, LocalTime time,
                       int partySize, String guestName, String phone, ReservationStatus status) {
        this.id = id;
        this.tableId = tableId;
        this.date = date;
        this.time = time;
        this.partySize = partySize;
        this.guestName = guestName;
        this.phone = phone;
        this.status = status;
    }

    /** A copy of this reservation with status {@code CANCELLED}; this object is left unchanged. */
    public Reservation cancelled() {
        return new Reservation(id, tableId, date, time, partySize, guestName, phone, ReservationStatus.CANCELLED);
    }

    public Long getId() { return id; }
    public Long getTableId() { return tableId; }
    public LocalDate getDate() { return date; }
    public LocalTime getTime() { return time; }
    public int getPartySize() { return partySize; }
    public String getGuestName() { return guestName; }
    public String getPhone() { return phone; }
    public ReservationStatus getStatus() { return status; }
    public TableSlot getSlot() { return new TableSlot(tableId, date, time); }
}
