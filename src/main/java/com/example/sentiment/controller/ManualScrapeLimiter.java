package com.example.sentiment.controller;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 수동 수집의 전역 쿨다운. 호출자가 누구든 쿨다운 안에서는 한 번만 통과시켜
 * 수동 실행으로 발생하는 Gemini 호출 횟수의 상한을 정한다(기본 60초에 1회).
 */
@Component
public class ManualScrapeLimiter {

    private final Duration cooldown;
    private final Clock clock;
    private final AtomicReference<Instant> lastAccepted = new AtomicReference<>(Instant.EPOCH);

    @Autowired
    public ManualScrapeLimiter(@Value("${scrape.manual-cooldown:60s}") Duration cooldown) {
        this(cooldown, Clock.systemUTC());
    }

    ManualScrapeLimiter(Duration cooldown, Clock clock) {
        this.cooldown = cooldown;
        this.clock = clock;
    }

    /**
     * @return 통과하면 빈 값, 쿨다운 중이면 남은 시간
     */
    public Optional<Duration> tryAcquire() {
        while (true) {
            Instant now = clock.instant();
            Instant last = lastAccepted.get();
            Instant availableAt = last.plus(cooldown);
            if (now.isBefore(availableAt)) {
                return Optional.of(Duration.between(now, availableAt));
            }
            // 동시에 두 요청이 들어와도 CAS에 성공한 하나만 통과한다
            if (lastAccepted.compareAndSet(last, now)) {
                return Optional.empty();
            }
        }
    }
}
