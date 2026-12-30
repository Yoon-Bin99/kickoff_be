package com.kickoff.be.errorlog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 종류·날짜(서울)별 건수 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * 상한을 넘어 묶지 못한 오류는 {@link #OVERFLOW_ERROR}·{@link #OVERFLOW_WARN} 을 종류 자리에 두고
 * 건수만 센다 — 응답의 {@code summary.overflowCount} 가 여기서 나온다.
 */
@Entity
@Table(name = "server_error_daily")
@IdClass(ServerErrorDaily.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServerErrorDaily {

    public static final String OVERFLOW_ERROR = "overflow-error";
    public static final String OVERFLOW_WARN = "overflow-warn";

    @Id
    @Column(name = "group_id", length = 16)
    private String groupId;

    @Id
    @Column(name = "occurred_on")
    private LocalDate day;

    @Column(name = "error_level", nullable = false, length = 5)
    private String level;

    @Column(name = "event_count", nullable = false)
    private long eventCount;

    public ServerErrorDaily(String groupId, LocalDate day, String level, long eventCount) {
        this.groupId = groupId;
        this.day = day;
        this.level = level;
        this.eventCount = eventCount;
    }

    public static String overflowId(String level) {
        return "WARN".equals(level) ? OVERFLOW_WARN : OVERFLOW_ERROR;
    }

    public void add(long count) {
        eventCount += count;
    }

    /** 복합 키 — 종류와 날짜. */
    @Getter
    @NoArgsConstructor
    @lombok.AllArgsConstructor
    @lombok.EqualsAndHashCode
    public static class Key implements Serializable {

        private String groupId;
        private LocalDate day;
    }
}
