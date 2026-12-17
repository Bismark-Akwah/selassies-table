package com.selassies.table.repository;

import com.selassies.table.model.ReservationEvent;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

// Append-only log of reservation changes. It can only add and read events; nothing here can
// edit or remove one, so the record of what happened cannot be rewritten.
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

    /** Events for one reservation, oldest first. Sorted by sequence, not list position, so ordering
     *  stays right even if two appends race between taking a number and adding to the list. */
    public List<ReservationEvent> findByReservationId(Long reservationId) {
        return events.stream()
                .filter(e -> e.reservationId().equals(reservationId))
                .sorted(Comparator.comparing(ReservationEvent::sequence))
                .toList();
    }
}
