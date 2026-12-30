package com.kickoff.be.errorlog.capture;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 반영 전의 오류를 메모리에 종류별로 모은다 (계약서 §7-3 「서버 오류 기록」).
 *
 * 한 건마다 DB 에 쓰지 않는 이유: 오류는 몰려서 난다. DB 가 느려서 나는 오류를 DB 에 한 건씩
 * 쓰면 그 자체가 부하가 된다. 그래서 여기 모았다가 반영 작업이 1분마다 한 번에 가져간다.
 *
 * <b>종류 수에 상한이 있다({@value #MAX_KINDS}).</b> 넘으면 새 종류는 묶지 않고 날짜·수준별
 * 건수만 센다(넘침). 메모리가 오류 때문에 끝없이 커지는 일을 막는다.
 *
 * appender 는 스프링 빈이 아니라 logback 이 들고 있으므로 이 수집기도 정적으로 하나를 둔다
 * ({@link #global()}). 테스트는 새로 만들어 쓸 수 있다.
 */
public final class ErrorCollector {

    public static final int MAX_KINDS = 500;

    private static final ErrorCollector GLOBAL = new ErrorCollector();

    /**
     * 이 스레드의 로그를 기록하지 않는다는 표시. 반영 작업이 켠다 — 반영하다 난 오류(DB 가 죽어
     * 라이브러리가 남기는 ERROR 등)가 다시 기록되면 끝없이 되먹는다 (계약서 §7-3 「정확도」).
     */
    private static final ThreadLocal<Boolean> SUPPRESSED = new ThreadLocal<>();

    private Map<String, Pending> pending = new HashMap<>();
    private Map<Overflow, Long> overflow = new HashMap<>();
    private volatile String version;

    public static ErrorCollector global() {
        return GLOBAL;
    }

    public static boolean suppressed() {
        return SUPPRESSED.get() != null;
    }

    /** 이 스레드에서 {@code task} 가 도는 동안 난 로그는 기록하지 않는다. */
    public static void runSuppressed(Runnable task) {
        boolean outer = suppressed();
        SUPPRESSED.set(Boolean.TRUE);
        try {
            task.run();
        } finally {
            if (!outer) {
                SUPPRESSED.remove();
            }
        }
    }

    public String version() {
        return version;
    }

    public void version(String version) {
        this.version = version;
    }

    public synchronized void record(CapturedError error) {
        Pending existing = pending.get(error.id());
        if (existing != null) {
            existing.add(error);
        } else if (pending.size() < MAX_KINDS) {
            pending.put(error.id(), new Pending(error));
        } else {
            overflow.merge(new Overflow(error.day(), error.level()), 1L, Long::sum);
        }
    }

    /** 모은 것을 통째로 가져가고 비운다. */
    public synchronized Snapshot drain() {
        Snapshot snapshot = new Snapshot(new ArrayList<>(pending.values()), overflow);
        pending = new HashMap<>();
        overflow = new HashMap<>();
        return snapshot;
    }

    /** 반영에 실패한 것을 되돌려 놓는다 — 다음 주기에 다시 시도한다. 상한은 그대로 지킨다. */
    public synchronized void restore(Snapshot snapshot) {
        for (Pending kind : snapshot.groups()) {
            Pending existing = pending.get(kind.latest.id());
            if (existing != null) {
                existing.merge(kind);
            } else if (pending.size() < MAX_KINDS) {
                pending.put(kind.latest.id(), kind);
            } else {
                kind.perDay.forEach((day, count) ->
                        overflow.merge(new Overflow(day, kind.latest.level()), count, Long::sum));
            }
        }
        snapshot.overflow().forEach((key, count) -> overflow.merge(key, count, Long::sum));
    }

    public synchronized void clear() {
        pending = new HashMap<>();
        overflow = new HashMap<>();
    }

    public synchronized int size() {
        return pending.size();
    }

    /** 반영 한 번 분량. */
    public record Snapshot(List<Pending> groups, Map<Overflow, Long> overflow) {

        public boolean isEmpty() {
            return groups.isEmpty() && overflow.isEmpty();
        }
    }

    /** 묶지 못하고 건수만 센 칸. */
    public record Overflow(LocalDate day, String level) {
    }

    /** 반영 전의 한 종류. 마지막으로 난 건의 칸들과 날짜별 건수를 든다. */
    public static final class Pending {

        private CapturedError latest;
        private OffsetDateTime firstSeenAt;
        private final Map<LocalDate, Long> perDay = new TreeMap<>();

        Pending(CapturedError first) {
            this.latest = first;
            this.firstSeenAt = first.occurredAt();
            perDay.put(first.day(), 1L);
        }

        void add(CapturedError error) {
            if (error.occurredAt().isBefore(firstSeenAt)) {
                firstSeenAt = error.occurredAt();
            }
            if (!error.occurredAt().isBefore(latest.occurredAt())) {
                latest = error;
            }
            perDay.merge(error.day(), 1L, Long::sum);
        }

        void merge(Pending other) {
            if (other.firstSeenAt.isBefore(firstSeenAt)) {
                firstSeenAt = other.firstSeenAt;
            }
            if (!other.latest.occurredAt().isBefore(latest.occurredAt())) {
                latest = other.latest;
            }
            other.perDay.forEach((day, count) -> perDay.merge(day, count, Long::sum));
        }

        public CapturedError latest() {
            return latest;
        }

        public OffsetDateTime firstSeenAt() {
            return firstSeenAt;
        }

        public Map<LocalDate, Long> perDay() {
            return perDay;
        }

        public long count() {
            return perDay.values().stream().mapToLong(Long::longValue).sum();
        }
    }
}
