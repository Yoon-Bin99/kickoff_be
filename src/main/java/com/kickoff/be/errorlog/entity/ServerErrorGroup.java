package com.kickoff.be.errorlog.entity;

import com.kickoff.be.errorlog.capture.CapturedError;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 서버 오류의 한 종류 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * 칸은 {@link CapturedError} 에서 온 것뿐이다 — 값이 섞일 수 있는 것은 담을 자리가 없다.
 * 위치·프레임·버전은 마지막으로 났을 때의 것으로 바꿔 둔다(줄 번호가 배포로 밀려도 같은 종류라서).
 */
@Entity
@Table(name = "server_error_groups")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServerErrorGroup {

    private static final String SEPARATOR = "\n";

    @Id
    @Column(length = 16)
    private String id;

    @Column(name = "error_level", nullable = false, length = 5)
    private String level;

    @Column(name = "exception_class")
    private String exceptionClass;

    @Column(name = "cause_classes", nullable = false, length = 1300)
    private String causeClasses;

    @Column(length = 500)
    private String location;

    @Column(nullable = false, length = 2600)
    private String frames;

    @Column(nullable = false)
    private String logger;

    @Column(name = "message_template", length = 200)
    private String messageTemplate;

    @Column(name = "http_method", length = 10)
    private String httpMethod;

    private String route;

    @Column(name = "first_seen_at", nullable = false)
    private OffsetDateTime firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private OffsetDateTime lastSeenAt;

    @Column(name = "total_count", nullable = false)
    private long totalCount;

    @Column(name = "last_version", length = 64)
    private String lastVersion;

    public static ServerErrorGroup first(CapturedError latest, OffsetDateTime firstSeenAt,
                                         long count) {
        ServerErrorGroup group = new ServerErrorGroup();
        group.id = latest.id();
        group.level = latest.level();
        group.logger = clip(latest.logger(), 255);
        group.messageTemplate = latest.messageTemplate();
        group.firstSeenAt = firstSeenAt;
        group.lastSeenAt = latest.occurredAt();
        group.totalCount = count;
        group.takeLatest(latest);
        return group;
    }

    /** 반영 한 번 분량을 더한다. */
    public void add(CapturedError latest, OffsetDateTime firstSeenAt, long count) {
        if (firstSeenAt.isBefore(this.firstSeenAt)) {
            this.firstSeenAt = firstSeenAt;
        }
        if (!latest.occurredAt().isBefore(lastSeenAt)) {
            lastSeenAt = latest.occurredAt();
            takeLatest(latest);
        }
        totalCount += count;
    }

    private void takeLatest(CapturedError latest) {
        exceptionClass = clip(latest.exceptionClass(), 255);
        causeClasses = join(latest.causeClasses(), 255, 1300);
        location = clip(latest.location(), 500);
        frames = join(latest.frames(), 500, 2600);
        httpMethod = clip(latest.httpMethod(), 10);
        route = clip(latest.route(), 255);
        lastVersion = clip(latest.version(), 64);
    }

    public List<String> causeClassList() {
        return split(causeClasses);
    }

    public List<String> frameList() {
        return split(frames);
    }

    private static List<String> split(String joined) {
        return joined == null || joined.isEmpty() ? List.of()
                : Arrays.asList(joined.split(SEPARATOR));
    }

    private static String join(List<String> items, int eachMax, int totalMax) {
        String joined = String.join(SEPARATOR,
                items.stream().map(item -> clip(item, eachMax)).toList());
        return clip(joined, totalMax);
    }

    private static String clip(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
