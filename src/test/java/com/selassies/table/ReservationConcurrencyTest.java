package com.selassies.table;

import com.selassies.table.dto.ReservationOutcome;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.exception.SlotUnavailableException;
import com.selassies.table.service.ReservationService;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// Many requests for the same slot arriving at the same moment must still produce exactly one reservation.
// A latch releases all threads together to maximise overlap. Passing raises confidence but cannot prove
// a race is impossible, so each scenario is repeated, each time on a fresh slot.
@SpringBootTest
class ReservationConcurrencyTest {

    private static final int THREADS = 20;
    private static final LocalTime TIME = LocalTime.of(19, 30);

    @Autowired
    private ReservationService service;

    @RepeatedTest(20)
    void onlyOneOfManySimultaneousBookingsForASlotSucceeds(RepetitionInfo repetition) throws Exception {
        LocalDate date = freshDate(2027, repetition);
        ReservationRequest request = new ReservationRequest(3L, date, TIME, 2, "Guest", "0200000000");

        Outcome outcome = runTogether(i -> () -> service.create(request));

        assertThat(outcome.succeeded()).isEqualTo(1);
        assertThat(outcome.rejected()).isEqualTo(THREADS - 1);
        assertThat(service.list(date)).hasSize(1);
    }

    @RepeatedTest(20)
    void creatingAndMovingIntoTheSameSlotAtOnceLetsOnlyOneWin(RepetitionInfo repetition) throws Exception {
        LocalDate date = freshDate(2028, repetition);
        ReservationRequest request = new ReservationRequest(3L, date, TIME, 2, "Guest", "0200000000");

        // One thread moves existing reservation 2 into the slot while the others try to book it.
        Outcome outcome = runTogether(i -> i == 0
                ? () -> service.update(2L, request)
                : () -> service.create(request));

        assertThat(outcome.succeeded()).isEqualTo(1);
        assertThat(service.list(date)).hasSize(1);
    }

    @RepeatedTest(20)
    void simultaneousRetriesWithOneKeyCreateOneReservationAndReplayIt(RepetitionInfo repetition) throws Exception {
        LocalDate date = freshDate(2098, repetition);
        UUID key = UUID.randomUUID();
        ReserveTableRequest request = new ReserveTableRequest(date, TIME, 2, "Guest", "0200000000");
        Set<Long> ids = ConcurrentHashMap.newKeySet();
        AtomicInteger replays = new AtomicInteger();

        Outcome outcome = runTogether(i -> () -> {
            ReservationOutcome result = service.reserve(3L, key, request);
            ids.add(result.reservation().id());
            if (result.replayed()) {
                replays.incrementAndGet();
            }
            return result;
        });

        assertThat(outcome.succeeded()).isEqualTo(THREADS);   // every caller gets a 201...
        assertThat(ids).hasSize(1);                           // ...for the same reservation
        assertThat(replays).hasValue(THREADS - 1);
        assertThat(service.list(date)).hasSize(1);
    }

    @RepeatedTest(20)
    void simultaneousReservationsWithDifferentKeysLetOnlyOneWin(RepetitionInfo repetition) throws Exception {
        LocalDate date = freshDate(2099, repetition);
        ReserveTableRequest request = new ReserveTableRequest(date, TIME, 2, "Guest", "0200000000");

        Outcome outcome = runTogether(i -> () -> service.reserve(3L, UUID.randomUUID(), request));

        assertThat(outcome.succeeded()).isEqualTo(1);
        assertThat(outcome.rejected()).isEqualTo(THREADS - 1);
        assertThat(service.list(date)).hasSize(1);
    }

    private static LocalDate freshDate(int year, RepetitionInfo repetition) {
        return LocalDate.of(year, 1, 1).plusDays(repetition.getCurrentRepetition());
    }

    private interface TaskFactory {
        Callable<Object> task(int index);
    }

    private record Outcome(int succeeded, int rejected) {}

    private static Outcome runTogether(TaskFactory factory) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
            for (int i = 0; i < THREADS; i++) {
                Callable<Object> task = factory.task(i);
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        task.call();
                        succeeded.incrementAndGet();
                    } catch (SlotUnavailableException e) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS); // rethrows anything other than a slot conflict
            }
        }
        return new Outcome(succeeded.get(), rejected.get());
    }
}
