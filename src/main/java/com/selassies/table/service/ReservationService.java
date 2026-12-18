package com.selassies.table.service;

import com.selassies.table.dto.ReservationHistoryEntry;
import com.selassies.table.dto.ReservationOutcome;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.exception.IdempotencyKeyReusedException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.PartyTooLargeException;
import com.selassies.table.mapper.ReservationMapper;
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
import java.time.LocalTime;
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
    private final BookingRules rules;
    private final Clock clock;

    private final ReentrantLock writeLock = new ReentrantLock();

    public ReservationService(ReservationRepository reservations, DiningTableRepository tables,
                              ReservationHistoryRepository history, IdempotencyRecordRepository idempotencyRecords,
                              BookingRules rules, Clock clock) {
        this.reservations = reservations;
        this.tables = tables;
        this.history = history;
        this.idempotencyRecords = idempotencyRecords;
        this.rules = rules;
        this.clock = clock;
    }

    public List<ReservationResponse> list(LocalDate date) {
        List<Reservation> found = date == null ? reservations.findAll() : reservations.findByDate(date);
        return found.stream().filter(Reservation::isConfirmed).map(ReservationMapper::toResponse).toList();
    }

    public ReservationResponse get(Long id) { return ReservationMapper.toResponse(findConfirmed(id)); }

    public ReservationResponse create(ReservationRequest request) {
        return withWriteLock(() -> {
            requireTable(request.tableId());
            rules.requireSlotFree(new TableSlot(request.tableId(), request.date(), request.time()), null);
            return ReservationMapper.toResponse(saveNewConfirmed(request.tableId(), request.date(), request.time(),
                    request.partySize(), request.guestName(), request.phone()));
        });
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        return withWriteLock(() -> {
            Reservation before = findConfirmed(id);
            requireTable(request.tableId());
            rules.requireSlotFree(new TableSlot(request.tableId(), request.date(), request.time()), id);
            Reservation saved = reservations.save(new Reservation(id, request.tableId(), request.date(),
                    request.time(), request.partySize(), request.guestName(), request.phone(), ReservationStatus.CONFIRMED));
            record(ReservationEventType.UPDATED, before, saved);
            return ReservationMapper.toResponse(saved);
        });
    }

    public ReservationOutcome reserve(Long tableId, UUID idempotencyKey, ReserveTableRequest request) {
        return withWriteLock(() -> {
            Optional<IdempotencyRecord> previous = idempotencyRecords.findByKey(idempotencyKey);
            if (previous.isPresent()) {
                if (!previous.get().matches(tableId, request)) {
                    throw new IdempotencyKeyReusedException(idempotencyKey);
                }
                return new ReservationOutcome(previous.get().response(), true);
            }

            DiningTable table = tables.findById(tableId)
                    .orElseThrow(() -> new NotFoundException("Table " + tableId + " not found"));
            if (request.partySize() > table.getSeats()) {
                throw new PartyTooLargeException(tableId, table.getSeats(), request.partySize());
            }
            rules.requireNotInPast(request.date(), request.time());
            rules.requireSlotFree(new TableSlot(tableId, request.date(), request.time()), null);

            Reservation saved = saveNewConfirmed(tableId, request.date(), request.time(), request.partySize(),
                    request.guestName(), request.phone());
            ReservationResponse response = ReservationMapper.toResponse(saved);
            idempotencyRecords.save(new IdempotencyRecord(idempotencyKey, tableId, request, response, clock.instant()));
            return new ReservationOutcome(response, false);
        });
    }

    public void cancel(Long id) {
        withWriteLock(() -> {
            Reservation before = findConfirmed(id);
            Reservation saved = reservations.save(before.cancelled());
            record(ReservationEventType.CANCELLED, before, saved);
            return null;
        });
    }

    public List<ReservationHistoryEntry> history(Long id) {
        reservations.findById(id).orElseThrow(() -> notFound(id));
        return history.findByReservationId(id).stream().map(ReservationMapper::toHistoryEntry).toList();
    }

    private Reservation findConfirmed(Long id) {
        return reservations.findById(id).filter(Reservation::isConfirmed).orElseThrow(() -> notFound(id));
    }

    private void record(ReservationEventType type, Reservation before, Reservation after) {
        history.append(new ReservationEvent(null, after.getId(), type, clock.instant(), before, after));
    }

    private Reservation saveNewConfirmed(Long tableId, LocalDate date, LocalTime time, int partySize,
                                         String guestName, String phone) {
        Reservation saved = reservations.save(new Reservation(null, tableId, date, time, partySize,
                guestName, phone, ReservationStatus.CONFIRMED));
        record(ReservationEventType.CREATED, null, saved);
        return saved;
    }

    private <T> T withWriteLock(Supplier<T> action) {
        writeLock.lock();
        try {
            return action.get();
        } finally {
            writeLock.unlock();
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
}
