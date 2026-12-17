package com.selassies.table.service;

import com.selassies.table.dto.ReservationHistoryEntry;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReservationSnapshot;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationEvent;
import com.selassies.table.model.ReservationEventType;
import com.selassies.table.model.ReservationStatus;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.ReservationHistoryRepository;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final DiningTableRepository tables;
    private final ReservationHistoryRepository history;
    private final Clock clock;

    public ReservationService(ReservationRepository reservations, DiningTableRepository tables,
                              ReservationHistoryRepository history, Clock clock) {
        this.reservations = reservations;
        this.tables = tables;
        this.history = history;
        this.clock = clock;
    }

    // The existing endpoints show only confirmed reservations. Cancelled ones are kept for history,
    // but to these endpoints they look exactly as they did when DELETE erased them.
    public List<ReservationResponse> list(LocalDate date) {
        List<Reservation> found = date == null ? reservations.findAll() : reservations.findByDate(date);
        return found.stream().filter(ReservationService::isConfirmed).map(ReservationService::toResponse).toList();
    }

    public ReservationResponse get(Long id) { return toResponse(findConfirmed(id)); }

    public ReservationResponse create(ReservationRequest request) {
        requireTable(request.tableId());
        Reservation saved = reservations.save(new Reservation(null, request.tableId(), request.date(),
                request.time(), request.partySize(), request.guestName(), request.phone(), ReservationStatus.CONFIRMED));
        record(ReservationEventType.CREATED, null, saved);
        return toResponse(saved);
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        Reservation before = findConfirmed(id);
        requireTable(request.tableId());
        Reservation saved = reservations.save(new Reservation(id, request.tableId(), request.date(),
                request.time(), request.partySize(), request.guestName(), request.phone(), ReservationStatus.CONFIRMED));
        record(ReservationEventType.UPDATED, before, saved);
        return toResponse(saved);
    }

    // The single way a reservation stops holding its slot. Kept as one method so the coming
    // waitlist has exactly one place to react when a table frees up.
    public void cancel(Long id) {
        Reservation before = findConfirmed(id);
        Reservation saved = reservations.save(before.cancelled());
        record(ReservationEventType.CANCELLED, before, saved);
    }

    // Unlike get(), this finds cancelled reservations too: reconstructing them is the point.
    public List<ReservationHistoryEntry> history(Long id) {
        reservations.findById(id).orElseThrow(() -> notFound(id));
        return history.findByReservationId(id).stream().map(ReservationService::toHistoryEntry).toList();
    }

    private Reservation findConfirmed(Long id) {
        return reservations.findById(id).filter(ReservationService::isConfirmed).orElseThrow(() -> notFound(id));
    }

    private void record(ReservationEventType type, Reservation before, Reservation after) {
        history.append(new ReservationEvent(null, after.getId(), type, clock.instant(), before, after));
    }

    private void requireTable(Long tableId) {
        if (!tables.existsById(tableId)) {
            throw new NotFoundException("Table " + tableId + " not found");
        }
    }

    private static NotFoundException notFound(Long id) {
        return new NotFoundException("Reservation " + id + " not found");
    }

    private static boolean isConfirmed(Reservation r) {
        return r.getStatus() == ReservationStatus.CONFIRMED;
    }

    static ReservationResponse toResponse(Reservation r) {
        return new ReservationResponse(r.getId(), r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone());
    }

    static ReservationHistoryEntry toHistoryEntry(ReservationEvent e) {
        return new ReservationHistoryEntry(e.sequence(), e.type(), e.occurredAt(),
                e.before() == null ? null : toSnapshot(e.before()), toSnapshot(e.after()));
    }

    static ReservationSnapshot toSnapshot(Reservation r) {
        return new ReservationSnapshot(r.getTableId(), r.getDate(), r.getTime(), r.getPartySize(),
                r.getGuestName(), r.getPhone(), r.getStatus());
    }
}
