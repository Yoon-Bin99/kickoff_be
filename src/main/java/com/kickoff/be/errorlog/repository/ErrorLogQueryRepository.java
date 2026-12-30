package com.kickoff.be.errorlog.repository;

import com.kickoff.be.errorlog.entity.ServerErrorDaily;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * 오류 기록 화면의 집계 (계약서 §7-3 「서버 오류 기록」). 전부 집계 쿼리라 행을 다 읽어 세지 않는다.
 */
@Repository
@RequiredArgsConstructor
public class ErrorLogQueryRepository {

    private static final List<String> OVERFLOW_IDS =
            List.of(ServerErrorDaily.OVERFLOW_ERROR, ServerErrorDaily.OVERFLOW_WARN);

    private final EntityManager entityManager;

    /** 날짜·수준별 건수 — 넘침 건수도 포함한다(그날 난 오류이기는 하므로). */
    public record DayLevelCount(LocalDate day, String level, long count) {
    }

    /** 종류 하나와 기간 안의 건수. */
    public record GroupCount(String id, long count) {
    }

    public List<DayLevelCount> countPerDayAndLevel(LocalDate from) {
        return entityManager.createQuery("""
                        select new com.kickoff.be.errorlog.repository\
                        .ErrorLogQueryRepository$DayLevelCount(d.day, d.level, sum(d.eventCount))
                        from ServerErrorDaily d
                        where d.day >= :from
                        group by d.day, d.level""", DayLevelCount.class)
                .setParameter("from", from)
                .getResultList();
    }

    public long overflowCount(LocalDate from) {
        return entityManager.createQuery("""
                        select coalesce(sum(d.eventCount), 0) from ServerErrorDaily d
                        where d.day >= :from and d.groupId in :overflow""", Long.class)
                .setParameter("from", from)
                .setParameter("overflow", OVERFLOW_IDS)
                .getSingleResult();
    }

    /** 기간 안에 한 번이라도 난 종류의 수. {@code level} 이 null 이면 수준을 가리지 않는다. */
    public long countGroups(LocalDate from, String level) {
        TypedQuery<Long> query = entityManager.createQuery("""
                        select count(distinct d.groupId) from ServerErrorDaily d
                        where d.day >= :from and d.groupId not in :overflow"""
                        + (level == null ? "" : " and d.level = :level"), Long.class)
                .setParameter("from", from)
                .setParameter("overflow", OVERFLOW_IDS);
        if (level != null) {
            query.setParameter("level", level);
        }
        return query.getSingleResult();
    }

    /**
     * 기간 안에 난 종류 한 쪽 — 마지막 발생이 늦은 순, 같으면 id 순. 종류의 나머지 칸은 부르는
     * 쪽이 id 로 한 번에 읽는다.
     */
    public List<GroupCount> pageGroups(LocalDate from, String level, int page, int size) {
        TypedQuery<GroupCount> query = entityManager.createQuery("""
                        select new com.kickoff.be.errorlog.repository\
                        .ErrorLogQueryRepository$GroupCount(g.id, sum(d.eventCount))
                        from ServerErrorDaily d join ServerErrorGroup g on g.id = d.groupId
                        where d.day >= :from"""
                        + (level == null ? "" : " and g.level = :level")
                        + """

                        group by g.id, g.lastSeenAt
                        order by g.lastSeenAt desc, g.id asc""", GroupCount.class)
                .setParameter("from", from)
                .setFirstResult(page * size)
                .setMaxResults(size);
        if (level != null) {
            query.setParameter("level", level);
        }
        return query.getResultList();
    }
}
