package com.kickoff.be.admin.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * 관리자 화면의 숫자를 센다 (계약서 §7-3, v1.42.0) — 대시보드와 시스템 상태.
 *
 * <b>행을 읽어 세지 않는다.</b> 전부 {@code count}·{@code sum}·{@code group by} 한 번씩이다.
 *
 * <b>날짜별 셈에 DB 의 날짜 함수를 쓰지 않는다.</b> 날짜를 자르는 함수와 시간대 처리가 H2(개발)와
 * PostgreSQL(운영)에서 다르고, 시각 칸은 시간대 없이 저장된다. 대신 서울 기준 날짜 경계를
 * 자바에서 만들어 {@code sum(case when 경계 안 then 1 else 0 end)} 로 구간마다 센다 — 경계는
 * 파라미터로 묶여 들어가므로 시간대 변환은 다른 조회와 똑같이 Hibernate 가 한다.
 */
@Repository
@RequiredArgsConstructor
public class AdminQueryRepository {

    private static final String VISIBLE_POST = "(p.moderation.status is null"
            + " or (p.moderation.status = com.kickoff.be.common.ModerationStatus.HIDDEN"
            + " and p.moderation.until < :now))";

    /**
     * 지금 모집 중인 글 — {@code OPEN} 이고 경기 시각이 지금 이후, 가림이 걸려 있지 않다.
     * 글 목록(§5)이 보여 주는 조건과 같다.
     */
    private static final String OPEN_POST = "p.status = com.kickoff.be.post.entity.PostStatus.OPEN"
            + " and p.matchAt >= :now and " + VISIBLE_POST;

    private final EntityManager em;

    /** 시각 칸 하나를 기준으로 한 [시작, 끝) 구간. */
    public record Window(OffsetDateTime from, OffsetDateTime to) {
    }

    /** 셀 대상. JPQL 의 엔터티·별칭·시각 칸·추가 조건 — 전부 이 클래스 안의 상수다. */
    public enum Counted {
        USERS("User", "u", "createdAt", null),
        TEAMS("Team", "t", "createdAt", null),
        POSTS("MatchPost", "p", "createdAt", null),
        /** 지금도 성사 상태인 것만, 수락된 시각 기준 (계약서 §7-3). */
        MATCHES("MatchRequest", "r", "acceptedAt",
                "r.status = com.kickoff.be.matchrequest.entity.RequestStatus.ACCEPTED"),
        REPORTS("Report", "r", "createdAt", null),
        /** 이용자가 보낸 것만 — AI·운영자의 답은 세지 않는다 (계약서 §7-3). */
        SUPPORT_MESSAGES("SupportMessage", "m", "createdAt",
                "m.sender = com.kickoff.be.support.entity.SupportSender.USER");

        private final String entity;
        private final String alias;
        private final String timeField;
        private final String condition;

        Counted(String entity, String alias, String timeField, String condition) {
            this.entity = entity;
            this.alias = alias;
            this.timeField = timeField;
            this.condition = condition;
        }
    }

    /**
     * 구간마다 건수를 센다. 구간은 겹쳐도 되고 이어져도 된다. 한 번의 조회다.
     *
     * @return {@code windows} 와 같은 순서의 건수
     */
    public long[] countPerWindow(Counted counted, List<Window> windows) {
        if (windows.isEmpty()) {
            return new long[0];
        }
        String time = counted.alias + "." + counted.timeField;
        StringBuilder jpql = new StringBuilder("select ");
        for (int i = 0; i < windows.size(); i++) {
            if (i > 0) {
                jpql.append(", ");
            }
            jpql.append("sum(case when ").append(time).append(" >= :f").append(i)
                    .append(" and ").append(time).append(" < :t").append(i)
                    .append(" then 1 else 0 end)");
        }
        // 가장 넓은 범위로 먼저 거른다 — 인덱스를 탈 수 있고, 범위 밖 행은 더할 것도 없다.
        jpql.append(" from ").append(counted.entity).append(' ').append(counted.alias)
                .append(" where ").append(time).append(" >= :lo and ").append(time).append(" < :hi");
        if (counted.condition != null) {
            jpql.append(" and ").append(counted.condition);
        }
        var query = em.createQuery(jpql.toString());
        OffsetDateTime lo = windows.get(0).from();
        OffsetDateTime hi = windows.get(0).to();
        for (int i = 0; i < windows.size(); i++) {
            Window window = windows.get(i);
            query.setParameter("f" + i, window.from());
            query.setParameter("t" + i, window.to());
            lo = window.from().isBefore(lo) ? window.from() : lo;
            hi = window.to().isAfter(hi) ? window.to() : hi;
        }
        query.setParameter("lo", lo);
        query.setParameter("hi", hi);
        Object result = query.getSingleResult();
        Object[] row = result instanceof Object[] array ? array : new Object[] {result};
        long[] counts = new long[windows.size()];
        for (int i = 0; i < counts.length; i++) {
            // 대상 행이 하나도 없으면 sum 은 null 이다.
            counts[i] = row[i] == null ? 0 : ((Number) row[i]).longValue();
        }
        return counts;
    }

    public long users() {
        return count("select count(u) from User u");
    }

    public long teams() {
        return count("select count(t) from Team t");
    }

    public long posts() {
        return count("select count(p) from MatchPost p");
    }

    public long openPosts(OffsetDateTime now) {
        return em.createQuery("select count(p) from MatchPost p where " + OPEN_POST, Long.class)
                .setParameter("now", now)
                .getSingleResult();
    }

    public long matches() {
        return count("select count(r) from MatchRequest r"
                + " where r.status = com.kickoff.be.matchrequest.entity.RequestStatus.ACCEPTED");
    }

    public long reviews() {
        return count("select count(r) from Review r");
    }

    public long reportsWithStatus(String status) {
        return em.createQuery("select count(r) from Report r where r.status = "
                        + "com.kickoff.be.report.entity.ReportStatus." + status, Long.class)
                .getSingleResult();
    }

    /**
     * 처리 중인 신고(OPEN·TEMP_HIDDEN) 가운데 대상의 임시 가림 기한이 지금부터 {@code soon} 사이인
     * 신고 건수. 대상 종류마다 가림이 다른 칸에 있어 세 번 센다. 채팅 메시지 신고는 가림이 없다.
     */
    public long hideExpiringSoon(OffsetDateTime now, OffsetDateTime soon) {
        String base = "select count(r) from Report r where r.status in ("
                + "com.kickoff.be.report.entity.ReportStatus.OPEN, "
                + "com.kickoff.be.report.entity.ReportStatus.TEMP_HIDDEN)"
                + " and r.targetType = com.kickoff.be.report.entity.ReportTargetType.";
        String hidden = " = com.kickoff.be.common.ModerationStatus.HIDDEN";
        String posts = base + "POST and exists (select 1 from MatchPost x where x.id = r.targetId"
                + " and x.moderation.status" + hidden
                + " and x.moderation.until >= :now and x.moderation.until <= :soon)";
        String reviews = base + "REVIEW and exists (select 1 from Review x where x.id = r.targetId"
                + " and x.moderation.status" + hidden
                + " and x.moderation.until >= :now and x.moderation.until <= :soon)";
        String teams = base + "TEAM and exists (select 1 from Team x where x.id = r.targetId"
                + " and x.introductionModeration.status" + hidden
                + " and x.introductionModeration.until >= :now"
                + " and x.introductionModeration.until <= :soon)";
        long total = 0;
        for (String jpql : List.of(posts, reviews, teams)) {
            total += em.createQuery(jpql, Long.class)
                    .setParameter("now", now)
                    .setParameter("soon", soon)
                    .getSingleResult();
        }
        return total;
    }

    /** 운영자 연결 상태인 문의방 중 마지막 메시지를 이용자가 보낸 방 (계약서 §7-3). */
    public long supportWaiting() {
        return count("""
                select count(room) from SupportRoom room
                where room.operatorMode = true
                  and exists (
                      select 1 from SupportMessage m
                      where m.user = room.user
                        and m.sender = com.kickoff.be.support.entity.SupportSender.USER
                        and m.id = (select max(m2.id) from SupportMessage m2
                                    where m2.user = room.user))
                """);
    }

    public long suspendedUsers(OffsetDateTime now) {
        return em.createQuery("select count(u) from User u where u.suspendedUntil > :now",
                        Long.class)
                .setParameter("now", now)
                .getSingleResult();
    }

    /** 지역별 팀 수. 지역이 비어 있는 팀은 뺀다. 순서는 정하지 않는다. */
    public Map<String, Long> teamsPerRegion() {
        return grouped(em.createQuery("""
                select t.region, count(t) from Team t
                where t.region is not null
                group by t.region
                """, Object[].class));
    }

    /** 지역별 모집 중인 글 수({@link #openPosts} 와 같은 정의). */
    public Map<String, Long> openPostsPerRegion(OffsetDateTime now) {
        return grouped(em.createQuery("select p.region, count(p) from MatchPost p where "
                        + OPEN_POST + " and p.region is not null group by p.region", Object[].class)
                .setParameter("now", now));
    }

    /** 채팅 서버로 전달을 기다리는 사건 — 아직 안 갔고 포기하지도 않은 것 (§10). */
    public long outboxPending() {
        return count("select count(o) from ChatOutbox o"
                + " where o.deliveredAt is null and o.deadAt is null");
    }

    /** 재시도를 포기한 사건 (§10). */
    public long outboxDead() {
        return count("select count(o) from ChatOutbox o where o.deadAt is not null");
    }

    /** 기다리는 사건 중 가장 오래된 것의 생성 시각. 없으면 null. */
    public OffsetDateTime oldestPendingAt() {
        return em.createQuery("select min(o.createdAt) from ChatOutbox o"
                        + " where o.deliveredAt is null and o.deadAt is null", OffsetDateTime.class)
                .getSingleResult();
    }

    private long count(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    private static Map<String, Long> grouped(TypedQuery<Object[]> query) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (Object[] row : new ArrayList<>(query.getResultList())) {
            String region = String.valueOf(row[0]).strip();
            if (!region.isEmpty()) {
                result.merge(region, ((Number) row[1]).longValue(), Long::sum);
            }
        }
        return result;
    }
}
