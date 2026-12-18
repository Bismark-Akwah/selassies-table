package com.selassies.table.service;

import com.selassies.table.dto.TableResponse;
import com.selassies.table.mapper.TableMapper;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.TableSlot;
import com.selassies.table.repository.DiningTableRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

@Service
public class AvailabilityService {

    private final DiningTableRepository tables;
    private final BookingRules rules;

    public AvailabilityService(DiningTableRepository tables, BookingRules rules) {
        this.tables = tables;
        this.rules = rules;
    }

    public List<TableResponse> availableTables(LocalDate date, LocalTime time, int partySize) {
        rules.requireNotInPast(date, time);
        return tables.findAll().stream()
                .filter(t -> t.getSeats() >= partySize)
                .filter(t -> rules.isSlotFree(new TableSlot(t.getId(), date, time), null))
                .sorted(Comparator.comparingInt(DiningTable::getSeats).thenComparing(DiningTable::getId))
                .map(TableMapper::toResponse)
                .toList();
    }
}
