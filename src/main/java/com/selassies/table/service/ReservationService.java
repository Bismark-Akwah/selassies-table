package com.selassies.table.service;

import com.selassies.table.dto.ReservationHistoryEntry;
import com.selassies.table.dto.ReservationOutcome;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.dto.TableResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReservationSnapshot;
import com.selassies.table.exception.IdempotencyKeyReusedException;
import com.selassies.table.exception.InvalidFieldException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.PartyTooLargeException;
import com.selassies.table.exception.SlotUnavailableException;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationEvent;
import com.selassies.table.model.ReservationEventType;
import com.selassies.table.model.ReservationStatus;
import com.selassies.table.model.TableSlot;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.IdempotencyRecordRepository;
import com.selassies.table.repository.ReservationHistoryRepository;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final DiningTableRepository tables;
    private final ReservationHistoryRepository history;
    private final IdempotencyRecordRepository idempotencyRecords;
    private final Clock clock;

    // Every write (create, update, cancel) runs while holding this lock, so "is the slot free?" and
    // "save it" happen as one step that no other write can slip between. Reads don't take it: the
    // maps are thread-safe and each Reservation is immutable, so a read sees a consistent object.
    // The service is a singleton, so this one lock is shared by every request in this JVM.
    // It does NOT coordinate several running instances; that would need a database constraint.
    private final ReentrantLock writeLock = new ReentrantLock();

    public ReservationService(ReservationRepository reservations, DiningTableRepository tables,
                              ReservationHistoryRepository history, IdempotencyRecordRepository idempotencyRecords,
                              Clock clock) {
        this.reservations = reservations;
        this.tables = tables;
        this.history = history;
        this.idempotencyRecords = idempotencyRecords;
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
        return withWriteLock(() -> {
            requireTable(request.tableId());
            requireSlotFree(new TableSlot(request.tableId(), request.date(), request.time()), null);
            return toResponse(saveNewConfirmed(request.tableId(), request.date(), request.time(),
                    request.partySize(), request.guestName(), request.phone()));
        });
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        return withWriteLock(() -> {
            Reservation before = findConfirmed(id);
            requireTable(request.tableId());
            requireSlotFree(new TableSlot(request.tableId(), request.date(), request.time()), id);
            Reservation saved = reservations.save(new Reservation(id, request.tableId(), request.date(),
                    request.time(), request.partySize(), request.guestName(), request.phone(), ReservationStatus.CONFIRMED));
            record(ReservationEventType.UPDATED, before, saved);
            return toResponse(saved);
        });
    }

    // POST /api/tables/{tableId}/reservations. The order of the checks is the contract in docs/API-DESIGN.md.
    // Everything runs under the write lock, so two calls with the same key can't both miss the record
    // and both book: the second waits, finds the first one's record and replays it.
    public ReservationOutcome reserve(Long tableId, UUID idempotencyKey, ReserveTableRequest request) {
        return withWriteLock(() -> {
            // 1. Key seen before? Replay or refuse. This comes first so a retry of a booking that
            //    succeeded is never told "slot taken" by its own reservation.
            Optional<IdempotencyRecord> previous = idempotencyRecords.findByKey(idempotencyKey);
            if (previous.isPresent()) {
                if (!previous.get().matches(tableId, request)) {
                    throw new IdempotencyKeyReusedException(idempotencyKey);
                }
                return new ReservationOutcome(previous.get().response(), true);
            }

            // 2. A new request: every check runs before anything is written, so a failure leaves no trace.
            DiningTable table = tables.findById(tableId)
                    .orElseThrow(() -> new NotFoundException("Table " + tableId + " not found"));
            if (request.partySize() > table.getSeats()) {
                throw new PartyTooLargeException(tableId, table.getSeats(), request.partySize());
            }
            requireNotInPast(request.date(), request.time());
            requireSlotFree(new TableSlot(tableId, request.date(), request.time()), null);

            // 3. Write the reservation, its history event and the key record together, still under the lock.
            Reservation saved = saveNewConfirmed(tableId, request.date(), request.time(), request.partySize(),
                    request.guestName(), request.phone());
            ReservationResponse response = toResponse(saved);
            idempotencyRecords.save(new IdempotencyRecord(idempotencyKey, tableId, request, response, clock.instant()));
            return new ReservationOutcome(response, false);
        });
    }

    // GET /api/availability: tables that seat the party and are free at the slot, smallest suitable table
    // first so a couple isn't offered the six-seater. It is advisory: it reads without the write lock, so a
    // table can be taken a moment after it is listed. The reserve endpoint stays the authority (it re-checks).
    public List<TableResponse> availableTables(LocalDate date, LocalTime time, int partySize) {
        requireNotInPast(date, time);
        return tables.findAll().stream()
                .filter(t -> t.getSeats() >= partySize)
                .filter(t -> isSlotFree(new TableSlot(t.getId(), date, time), null))
                .sorted(Comparator.comparingInt(DiningTable::getSeats).thenComparing(DiningTable::getId))
                .map(TableService::toResponse)
                .toList();
    }

    // The single way a reservation stops holding its slot. Kept as one method so the coming
    // waitlist has exactly one place to react when a table frees up.
    public void cancel(Long id) {
        withWriteLock(() -> {
            Reservation before = findConfirmed(id);
            Reservation saved = reservations.save(before.cancelled());
            record(ReservationEventType.CANCELLED, before, saved);
            return null;
        });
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

    // Shared by both ways of booking (the existing POST and the reserve endpoint). Call under the write lock.
    private Reservation saveNewConfirmed(Long tableId, LocalDate date, LocalTime time, int partySize,
                                         String guestName, String phone) {
        Reservation saved = reservations.save(new Reservation(null, tableId, date, time, partySize,
                guestName, phone, ReservationStatus.CONFIRMED));
        record(ReservationEventType.CREATED, null, saved);
        return saved;
    }

    // "Now" is the restaurant's local time from the injected Clock. A booking must start after it.
    private void requireNotInPast(LocalDate date, LocalTime time) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (date.isBefore(now.toLocalDate())) {
            throw new InvalidFieldException("date", "must not be in the past");
        }
        if (date.equals(now.toLocalDate()) && !time.isAfter(now.toLocalTime())) {
            throw new InvalidFieldException("time", "must be later than the current time");
        }
    }

    // Runs the action while holding the write lock. The finally block releases the lock even when
    // the action throws (404, 409), otherwise one failed request would block every later write.
    private <T> T withWriteLock(Supplier<T> action) {
        writeLock.lock();
        try {
            return action.get();
        } finally {
            writeLock.unlock();
        }
    }

    // The one definition of "free", used both to enforce bookings and to answer availability, so the two
    // can never disagree. A slot is taken if another confirmed reservation holds it. A reservation never
    // conflicts with itself, so an update that keeps its own slot passes (excludingId is null otherwise).
    private boolean isSlotFree(TableSlot slot, Long excludingId) {
        return reservations.findBySlot(slot).stream()
                .noneMatch(r -> isConfirmed(r) && !r.getId().equals(excludingId));
    }

    private void requireSlotFree(TableSlot slot, Long excludingId) {
        if (!isSlotFree(slot, excludingId)) {
            throw new SlotUnavailableException(slot);
        }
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
