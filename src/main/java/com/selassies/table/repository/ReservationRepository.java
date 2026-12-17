package com.selassies.table.repository;

import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationStatus;
import com.selassies.table.model.TableSlot;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// Holds every reservation ever made, cancelled ones included. There is deliberately no delete method:
// cancelling is a status change, so a disputed booking can always be looked up.
@Repository
public class ReservationRepository {

    private final Map<Long, Reservation> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public ReservationRepository() {
        save(new Reservation(null, 2L, LocalDate.of(2026, 12, 12), LocalTime.of(19, 0), 4, "Ama Owusu", "0244000111",
                ReservationStatus.CONFIRMED));
        save(new Reservation(null, 1L, LocalDate.of(2026, 12, 12), LocalTime.of(20, 0), 2, "Kofi Mensah", "0201234567",
                ReservationStatus.CONFIRMED));
    }

    public List<Reservation> findAll() {
        return store.values().stream().sorted(Comparator.comparing(Reservation::getId)).toList();
    }

    public List<Reservation> findByDate(LocalDate date) {
        return findAll().stream().filter(r -> r.getDate().equals(date)).toList();
    }

    public Optional<Reservation> findById(Long id) { return Optional.ofNullable(store.get(id)); }

    /** Every reservation for the slot, whatever its status. */
    public List<Reservation> findBySlot(TableSlot slot) {
        return store.values().stream().filter(r -> r.getSlot().equals(slot)).toList();
    }

    public Reservation save(Reservation r) {
        Long id = r.getId() != null ? r.getId() : sequence.incrementAndGet();
        Reservation saved = new Reservation(id, r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone(), r.getStatus());
        store.put(id, saved);
        return saved;
    }
}
