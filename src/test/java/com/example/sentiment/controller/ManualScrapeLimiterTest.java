package com.example.sentiment.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

class ManualScrapeLimiterTest {

    /** 테스트에서 시간을 직접 움직이는 시계 */
    static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-04T00:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    @Test
    void 쿨다운_안에서는_한_번만_통과하고_남은_시간을_알려준다() {
        MutableClock clock = new MutableClock();
        ManualScrapeLimiter limiter = new ManualScrapeLimiter(Duration.ofSeconds(60), clock);

        assertThat(limiter.tryAcquire()).isEmpty();

        clock.advance(Duration.ofSeconds(20));
        assertThat(limiter.tryAcquire()).contains(Duration.ofSeconds(40));

        clock.advance(Duration.ofSeconds(40));
        assertThat(limiter.tryAcquire()).isEmpty();
    }

    @Test
    void 동시에_몰린_요청_중_하나만_통과한다() throws Exception {
        ManualScrapeLimiter limiter = new ManualScrapeLimiter(Duration.ofMinutes(1), Clock.systemUTC());
        int threads = 16;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return limiter.tryAcquire().isEmpty();
                }));
            }
            start.countDown();

            long passed = 0;
            for (Future<Boolean> f : results) if (f.get()) passed++;
            assertThat(passed).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }
}
