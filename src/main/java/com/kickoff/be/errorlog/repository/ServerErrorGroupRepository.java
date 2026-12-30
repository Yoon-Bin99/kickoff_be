package com.kickoff.be.errorlog.repository;

import com.kickoff.be.errorlog.entity.ServerErrorGroup;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServerErrorGroupRepository extends JpaRepository<ServerErrorGroup, String> {

    /** 마지막 발생 뒤 보관 기간이 지난 종류 (계약서 §7-3 「보관」). 날짜별 건수를 먼저 지울 것. */
    @Modifying
    @Query("delete from ServerErrorGroup g where g.lastSeenAt < :cutoff")
    int deleteByLastSeenAtBefore(@Param("cutoff") OffsetDateTime cutoff);
}
