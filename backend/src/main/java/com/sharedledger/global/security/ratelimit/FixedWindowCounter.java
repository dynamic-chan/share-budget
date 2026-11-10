package com.sharedledger.global.security.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 키별 고정 구간 카운터 + 차단 시각 (서버 메모리).
 * <p>
 * 한계: 서버를 재시작하면 초기화되고, 여러 인스턴스 사이에 공유되지 않는다.
 * 서버를 여러 대로 늘리면 Redis 등 공유 저장소로 옮겨야 한다 (D-29).
 */
public class FixedWindowCounter {

    private static final int PURGE_THRESHOLD = 10_000;

    private record Entry(Instant windowStart, int count, Instant blockedUntil) {
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    public FixedWindowCounter(Clock clock) {
        this.clock = clock;
    }

    /** 차단 중이면 남은 시간 */
    public Optional<Duration> blockedFor(String key) {
        Entry e = entries.get(key);
        Instant now = clock.instant();
        if (e == null || e.blockedUntil() == null || !now.isBefore(e.blockedUntil())) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(now, e.blockedUntil()));
    }

    /**
     * 1회 기록. 구간 안에서 limit 을 넘으면 그 시점부터 block 동안 차단하고 남은 시간을 돌려준다.
     * 이미 차단 중이면 횟수를 늘리지 않고 남은 시간을 돌려준다.
     */
    public Optional<Duration> hit(String key, int limit, Duration window, Duration block) {
        purgeIfLarge();
        Instant now = clock.instant();
        Entry updated = entries.compute(key, (k, e) -> {
            if (e != null && e.blockedUntil() != null && now.isBefore(e.blockedUntil())) {
                return e;
            }
            boolean expired = e == null || !now.isBefore(e.windowStart().plus(window));
            int count = expired ? 1 : e.count() + 1;
            Instant start = expired ? now : e.windowStart();
            return new Entry(start, count, count > limit ? now.plus(block) : null);
        });
        return updated.blockedUntil() == null ? Optional.empty() : Optional.of(Duration.between(now, updated.blockedUntil()));
    }

    public void reset(String key) {
        entries.remove(key);
    }

    /** 오래된 항목 정리 (메모리 무한 증가 방지) */
    private void purgeIfLarge() {
        if (entries.size() < PURGE_THRESHOLD) return;
        Instant now = clock.instant();
        entries.entrySet().removeIf(en -> {
            Entry e = en.getValue();
            boolean blocked = e.blockedUntil() != null && now.isBefore(e.blockedUntil());
            return !blocked && now.isAfter(e.windowStart().plus(Duration.ofHours(1)));
        });
    }
}
