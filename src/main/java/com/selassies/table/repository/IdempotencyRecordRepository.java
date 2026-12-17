package com.selassies.table.repository;

import com.selassies.table.model.IdempotencyRecord;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Idempotency records by key. Records are kept for the life of the process (no expiry yet).
// The service reads and writes them while holding its write lock, together with the reservation.
@Repository
public class IdempotencyRecordRepository {

    private final Map<UUID, IdempotencyRecord> store = new ConcurrentHashMap<>();

    public Optional<IdempotencyRecord> findByKey(UUID key) { return Optional.ofNullable(store.get(key)); }

    public IdempotencyRecord save(IdempotencyRecord record) {
        store.put(record.key(), record);
        return record;
    }
}
