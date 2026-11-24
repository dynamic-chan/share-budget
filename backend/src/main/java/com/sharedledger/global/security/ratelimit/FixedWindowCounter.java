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

    /** 이 수를 넘으면 끝난 항목을 정리한다 */
    private static final int PURGE_THRESHOLD = 10_000;
    /** 정리해도 이 수를 넘으면(여러 IP·계정으로 키를 마구 만드는 경우) 차단 중이 아닌 항목을 비운다 — 메모리 상한 */
    static final int MAX_ENTRIES = 50_000;

    /** expiresAt: 구간 끝과 차단 끝 중 늦은 시각 — 이 뒤로는 지워도 결과가 같다 */
    private record Entry(Instant windowStart, int count, Instant blockedUntil, Instant expiresAt) {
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
            if (isBlocked(e, now)) {
                return e;
            }
            boolean expired = e == null || !now.isBefore(e.windowStart().plus(window));
            int count = expired ? 1 : e.count() + 1;
            Instant start = expired ? now : e.windowStart();
            Instant blockedUntil = count > limit ? now.plus(block) : null;
            Instant windowEnd = start.plus(window);
            Instant expiresAt = blockedUntil != null && blockedUntil.isAfter(windowEnd) ? blockedUntil : windowEnd;
            return new Entry(start, count, blockedUntil, expiresAt);
        });
        return updated.blockedUntil() == null ? Optional.empty() : Optional.of(Duration.between(now, updated.blockedUntil()));
    }

    public void reset(String key) {
        entries.remove(key);
    }

    int size() {
        return entries.size();
    }

    private static boolean isBlocked(Entry e, Instant now) {
        return e != null && e.blockedUntil() != null && now.isBefore(e.blockedUntil());
    }

    /** 끝난 항목 정리 (메모리 무한 증가 방지) */
    private void purgeIfLarge() {
        if (entries.size() < PURGE_THRESHOLD) return;
        Instant now = clock.instant();
        entries.entrySet().removeIf(en -> !now.isBefore(en.getValue().expiresAt()));
        if (entries.size() <= MAX_ENTRIES) return;
        // 그래도 많으면 진행 중인 횟수는 버리고 차단만 남긴다 (차단을 풀어 주지는 않는다)
        entries.entrySet().removeIf(en -> !isBlocked(en.getValue(), now));
    }
}
