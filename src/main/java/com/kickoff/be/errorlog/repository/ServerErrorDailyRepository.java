package com.kickoff.be.errorlog.repository;

import com.kickoff.be.errorlog.entity.ServerErrorDaily;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServerErrorDailyRepository
        extends JpaRepository<ServerErrorDaily, ServerErrorDaily.Key> {

    /** 보관 기간이 지나 지워질 종류의 날짜별 건수 — 종류보다 먼저 지운다. */
    @Modifying
    @Query("""
            delete from ServerErrorDaily d where d.groupId in (
                select g.id from ServerErrorGroup g where g.lastSeenAt < :cutoff)""")
    int deleteOfGroupsLastSeenBefore(@Param("cutoff") OffsetDateTime cutoff);

    /** 계속 나는 종류라도 날짜별 건수는 최근 것만 둔다 (계약서 §7-3 「보관」). */
    @Modifying
    @Query("delete from ServerErrorDaily d where d.day < :firstKeptDay")
    int deleteByDayBefore(@Param("firstKeptDay") LocalDate firstKeptDay);
}
