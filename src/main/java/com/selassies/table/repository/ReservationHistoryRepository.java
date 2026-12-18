package com.selassies.table.repository;

import com.selassies.table.model.ReservationEvent;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

// Append-only: there is deliberately no way to edit or remove an event.
@Repository
public class ReservationHistoryRepository {

    private final List<ReservationEvent> events = new CopyOnWriteArrayList<>();
    private final AtomicLong sequence = new AtomicLong();

    public ReservationEvent append(ReservationEvent event) {
        ReservationEvent stored = new ReservationEvent(sequence.incrementAndGet(), event.reservationId(),
                event.type(), event.occurredAt(), event.before(), event.after());
        events.add(stored);
        return stored;
    }

    // Appends only happen under ReservationService's write lock, so numbers are added in order and a reader
    // never sees a gap. Sorting by sequence keeps the order correct even if a future writer appends outside it.
    public List<ReservationEvent> findByReservationId(Long reservationId) {
        return events.stream()
                .filter(e -> e.reservationId().equals(reservationId))
                .sorted(Comparator.comparing(ReservationEvent::sequence))
                .toList();
    }
}
