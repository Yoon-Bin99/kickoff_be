package com.kickoff.be.admin.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 관리자 대시보드 (계약서 §7-3, v1.42.0). 합계 숫자뿐이다 — 이름·연락처·글 내용은 없다.
 */
public record DashboardResponse(
        OffsetDateTime generatedAt,
        Totals totals,
        Periods periods,
        Todo todo,
        List<Day> daily,
        List<Region> regions
) {

    public record Totals(long users, long teams, long posts, long openPosts, long matches,
                         long reviews) {
    }

    public record Periods(Period today, Period last7Days, Period last30Days) {
    }

    public record Period(long newUsers, long newTeams, long newPosts, long matches, long reports,
                         long supportMessages) {
    }

    public record Todo(long openReports, long tempHiddenReports, long hideExpiringSoon,
                       long supportWaiting, long suspendedUsers) {
    }

    public record Day(LocalDate date, long newUsers, long newTeams, long newPosts, long matches) {
    }

    public record Region(String region, long teams, long openPosts) {
    }
}
