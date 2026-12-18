package com.selassies.table.service;

import com.selassies.table.exception.InvalidFieldException;
import com.selassies.table.exception.SlotUnavailableException;
import com.selassies.table.model.TableSlot;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Component
class BookingRules {

    private final ReservationRepository reservations;
    private final Clock clock;

    BookingRules(ReservationRepository reservations, Clock clock) {
        this.reservations = reservations;
        this.clock = clock;
    }

    boolean isSlotFree(TableSlot slot, Long excludingId) {
        return reservations.findBySlot(slot).stream()
                .noneMatch(r -> r.isConfirmed() && !r.getId().equals(excludingId));
    }

    void requireSlotFree(TableSlot slot, Long excludingId) {
        if (!isSlotFree(slot, excludingId)) {
            throw new SlotUnavailableException(slot);
        }
    }

    void requireNotInPast(LocalDate date, LocalTime time) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (date.isBefore(now.toLocalDate())) {
            throw new InvalidFieldException("date", "must not be in the past");
        }
        if (date.equals(now.toLocalDate()) && !time.isAfter(now.toLocalTime())) {
            throw new InvalidFieldException("time", "must be later than the current time");
        }
    }
}
