package com.kickoff.be.admin.service;

import com.kickoff.be.admin.dto.DashboardResponse;
import com.kickoff.be.admin.dto.DashboardResponse.Day;
import com.kickoff.be.admin.dto.DashboardResponse.Period;
import com.kickoff.be.admin.dto.DashboardResponse.Periods;
import com.kickoff.be.admin.dto.DashboardResponse.Region;
import com.kickoff.be.admin.dto.DashboardResponse.Todo;
import com.kickoff.be.admin.dto.DashboardResponse.Totals;
import com.kickoff.be.admin.repository.AdminQueryRepository;
import com.kickoff.be.admin.repository.AdminQueryRepository.Counted;
import com.kickoff.be.admin.repository.AdminQueryRepository.Window;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 대시보드의 숫자 (계약서 §7-3, v1.42.0).
 *
 * <b>날짜 경계는 Asia/Seoul</b>이다. "오늘"은 서울 기준 0시부터, 7일·30일은 오늘을 포함한다.
 *
 * <b>60초까지 들고 있다가 다시 준다</b>(계약서가 허용한 범위). 운영자가 화면을 여러 번 새로 고쳐도
 * 집계 쿼리가 매번 돌지 않게 하려는 것이다. {@code generatedAt} 은 <b>센 시각</b>이라, 들고 있던
 * 결과를 주면 그 시각도 그대로다 — FE 는 이 시각을 "○시 ○분 기준"으로 적는다.
 */
@Service
public class AdminDashboardService {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final int DAYS = 30;
    private static final int WEEK = 7;
    private static final int MAX_REGIONS = 10;
    /** 임시 가림 기한이 이만큼 안으로 남으면 "곧 풀림"이다 (§7-2 의 강조 기준과 같다). */
    private static final Duration EXPIRING_SOON = Duration.ofDays(7);
    private static final Duration CACHE_LIFE = Duration.ofSeconds(60);

    private final AdminQueryRepository queries;
    private final Clock clock;

    private volatile DashboardResponse cached;

    @Autowired
    public AdminDashboardService(AdminQueryRepository queries) {
        this(queries, Clock.system(SEOUL));
    }

    AdminDashboardService(AdminQueryRepository queries, Clock clock) {
        this.queries = queries;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard() {
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        DashboardResponse held = cached;
        if (held != null && held.generatedAt().plus(CACHE_LIFE).isAfter(now)
                && !held.generatedAt().isAfter(now)) {
            return held;
        }
        DashboardResponse fresh = count(now);
        cached = fresh;
        return fresh;
    }

    /** 테스트가 방금 만든 데이터를 바로 보려고 부른다. */
    void evict() {
        cached = null;
    }

    private DashboardResponse count(OffsetDateTime now) {
        LocalDate today = now.atZoneSameInstant(SEOUL).toLocalDate();
        List<Window> days = new ArrayList<>(DAYS);
        for (int i = DAYS - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            days.add(new Window(startOf(date), startOf(date.plusDays(1))));
        }
        long[] users = queries.countPerWindow(Counted.USERS, days);
        long[] teams = queries.countPerWindow(Counted.TEAMS, days);
        long[] posts = queries.countPerWindow(Counted.POSTS, days);
        long[] matches = queries.countPerWindow(Counted.MATCHES, days);

        // 신고·문의는 날짜별이 필요 없어 기간 셋만 센다.
        List<Window> periods = List.of(span(days, 1), span(days, WEEK), span(days, DAYS));
        long[] reports = queries.countPerWindow(Counted.REPORTS, periods);
        long[] messages = queries.countPerWindow(Counted.SUPPORT_MESSAGES, periods);

        List<Day> daily = new ArrayList<>(DAYS);
        for (int i = 0; i < DAYS; i++) {
            daily.add(new Day(today.minusDays(DAYS - 1 - i), users[i], teams[i], posts[i],
                    matches[i]));
        }
        Periods byPeriod = new Periods(
                period(1, users, teams, posts, matches, reports[0], messages[0]),
                period(WEEK, users, teams, posts, matches, reports[1], messages[1]),
                period(DAYS, users, teams, posts, matches, reports[2], messages[2]));

        Totals totals = new Totals(queries.users(), queries.teams(), queries.posts(),
                queries.openPosts(now), queries.matches(), queries.reviews());
        Todo todo = new Todo(
                queries.reportsWithStatus("OPEN"),
                queries.reportsWithStatus("TEMP_HIDDEN"),
                queries.hideExpiringSoon(now, now.plus(EXPIRING_SOON)),
                queries.supportWaiting(),
                queries.suspendedUsers(now));
        return new DashboardResponse(now, totals, byPeriod, todo, daily, regions(now));
    }

    /** 마지막 {@code length} 일을 한 구간으로 — 오늘을 포함한다. */
    private static Window span(List<Window> days, int length) {
        return new Window(days.get(DAYS - length).from(), days.get(DAYS - 1).to());
    }

    /** 날짜별로 센 것을 마지막 {@code length} 일만큼 더한다. 같은 정의라 다시 세지 않는다. */
    private static Period period(int length, long[] users, long[] teams, long[] posts,
                                 long[] matches, long reports, long messages) {
        return new Period(tail(users, length), tail(teams, length), tail(posts, length),
                tail(matches, length), reports, messages);
    }

    private static long tail(long[] values, int length) {
        long sum = 0;
        for (int i = values.length - length; i < values.length; i++) {
            sum += values[i];
        }
        return sum;
    }

    /**
     * 팀이 많은 지역 순으로 최대 10개. 같으면 모집 중인 글이 많은 순, 그다음 이름순(계약서 §7-3).
     * 이름순은 자바에서 정한다 — DB 마다 한글 정렬 규칙이 달라 개발과 운영의 순서가 갈린다.
     */
    private List<Region> regions(OffsetDateTime now) {
        Map<String, Long> teams = queries.teamsPerRegion();
        Map<String, Long> openPosts = queries.openPostsPerRegion(now);
        return teams.entrySet().stream()
                .map(entry -> new Region(entry.getKey(), entry.getValue(),
                        openPosts.getOrDefault(entry.getKey(), 0L)))
                .sorted(Comparator.comparingLong(Region::teams).reversed()
                        .thenComparing(Comparator.comparingLong(Region::openPosts).reversed())
                        .thenComparing(Region::region))
                .limit(MAX_REGIONS)
                .toList();
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(SEOUL).toOffsetDateTime();
    }
}
