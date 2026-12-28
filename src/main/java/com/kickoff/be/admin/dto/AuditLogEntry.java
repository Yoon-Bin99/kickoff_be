package com.kickoff.be.admin.dto;

import com.kickoff.be.operator.entity.OperatorAuditLog;
import java.time.OffsetDateTime;

/**
 * 감사 기록 한 줄 (계약서 §7-3, v1.42.0).
 *
 * <b>대상 이용자는 번호로만 내린다.</b> 이름을 찾아 붙이면 접속기록 화면이 또 하나의 개인정보
 * 조회 창구가 된다. 이름을 붙이는 것은 운영자 자신의 별명뿐이다.
 *
 * @param operatorNickname 그 운영자 계정의 지금 별명. 계정이 없어졌으면 null
 */
public record AuditLogEntry(
        Long id,
        Long operatorUserId,
        String operatorNickname,
        String action,
        Long targetUserId,
        Long targetId,
        Long targetTeamId,
        String ip,
        OffsetDateTime createdAt
) {

    public static AuditLogEntry of(OperatorAuditLog log, String operatorNickname) {
        return new AuditLogEntry(log.getId(), log.getOperatorUserId(), operatorNickname,
                log.getAction(), log.getTargetUserId(), log.getTargetId(), log.getTargetTeamId(),
                log.getIp(), log.getCreatedAt());
    }
}
