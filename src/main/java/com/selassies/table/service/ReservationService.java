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

    // Every write holds this lock, so checking a slot and saving happen as one step. Reads don't need it
    // (thread-safe maps, immutable reservations). JVM-local: it does not coordinate several instances.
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

    // Cancelled reservations are kept, but hidden from the existing endpoints so they behave as before.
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

    // Check order is the contract in docs/API-DESIGN.md. The key check is under the lock too, so
    // simultaneous calls with one key create once and replay.
    public ReservationOutcome reserve(Long tableId, UUID idempotencyKey, ReserveTableRequest request) {
        return withWriteLock(() -> {
            // Key first, so a retry of a successful booking is never refused by its own reservation.
            Optional<IdempotencyRecord> previous = idempotencyRecords.findByKey(idempotencyKey);
            if (previous.isPresent()) {
                if (!previous.get().matches(tableId, request)) {
                    throw new IdempotencyKeyReusedException(idempotencyKey);
                }
                return new ReservationOutcome(previous.get().response(), true);
            }

            // Every check runs before the first write, so a failed request leaves no trace.
            DiningTable table = tables.findById(tableId)
                    .orElseThrow(() -> new NotFoundException("Table " + tableId + " not found"));
            if (request.partySize() > table.getSeats()) {
                throw new PartyTooLargeException(tableId, table.getSeats(), request.partySize());
            }
            requireNotInPast(request.date(), request.time());
            requireSlotFree(new TableSlot(tableId, request.date(), request.time()), null);

            Reservation saved = saveNewConfirmed(tableId, request.date(), request.time(), request.partySize(),
                    request.guestName(), request.phone());
            ReservationResponse response = toResponse(saved);
            idempotencyRecords.save(new IdempotencyRecord(idempotencyKey, tableId, request, response, clock.instant()));
            return new ReservationOutcome(response, false);
        });
    }

    // Smallest suitable table first. Advisory: reads without the lock; reserve re-checks under it.
    public List<TableResponse> availableTables(LocalDate date, LocalTime time, int partySize) {
        requireNotInPast(date, time);
        return tables.findAll().stream()
                .filter(t -> t.getSeats() >= partySize)
                .filter(t -> isSlotFree(new TableSlot(t.getId(), date, time), null))
                .sorted(Comparator.comparingInt(DiningTable::getSeats).thenComparing(DiningTable::getId))
                .map(TableService::toResponse)
                .toList();
    }

    // The only way a slot is freed: the single place the coming waitlist will hook into.
    public void cancel(Long id) {
        withWriteLock(() -> {
            Reservation before = findConfirmed(id);
            Reservation saved = reservations.save(before.cancelled());
            record(ReservationEventType.CANCELLED, before, saved);
            return null;
        });
    }

    // Includes cancelled reservations, unlike get().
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

    // Caller must hold the write lock.
    private Reservation saveNewConfirmed(Long tableId, LocalDate date, LocalTime time, int partySize,
                                         String guestName, String phone) {
        Reservation saved = reservations.save(new Reservation(null, tableId, date, time, partySize,
                guestName, phone, ReservationStatus.CONFIRMED));
        record(ReservationEventType.CREATED, null, saved);
        return saved;
    }

    private void requireNotInPast(LocalDate date, LocalTime time) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (date.isBefore(now.toLocalDate())) {
            throw new InvalidFieldException("date", "must not be in the past");
        }
        if (date.equals(now.toLocalDate()) && !time.isAfter(now.toLocalTime())) {
            throw new InvalidFieldException("time", "must be later than the current time");
        }
    }

    // finally: a request that fails with 404 or 409 must not keep the lock.
    private <T> T withWriteLock(Supplier<T> action) {
        writeLock.lock();
        try {
            return action.get();
        } finally {
            writeLock.unlock();
        }
    }

    // The one definition of "free", shared by bookings and availability. A reservation never conflicts
    // with itself (excludingId), so an update that keeps its slot passes.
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
