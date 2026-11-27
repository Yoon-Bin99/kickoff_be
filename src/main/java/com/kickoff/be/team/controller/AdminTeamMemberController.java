package com.kickoff.be.team.controller;

import com.kickoff.be.auth.jwt.LoginUser;
import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.team.service.TeamMemberService;
import com.kickoff.be.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 운영자의 명단 한 줄 삭제 (계약서 §7-2 「운영자 API」, v1.40.0).
 *
 * 가입한 적 없는 사람이 자기 이름을 지워 달라고 했는데 감독이 응하지 않을 때 쓴다.
 * 신고 건을 만들지 않는다 — 가림 상태가 없는 대상이고, 성질이 신고가 아니라 삭제 요구다.
 *
 * 다른 운영자 API 와 같이 {@link OperatorGuard} 한 줄로 세션 확인과 접속기록이 함께
 * 끝난다. <b>기록에는 teamId·memberId 만 남는다 — 이름은 남기지 않는다</b>(계약서 §7-2).
 */
@RestController
@RequiredArgsConstructor
public class AdminTeamMemberController {

    private final TeamMemberService teamMemberService;
    private final OperatorGuard operatorGuard;

    @DeleteMapping("/api/admin/teams/{teamId}/members/{memberId}")
    public ResponseEntity<Void> delete(@LoginUser User user,
                                       @PathVariable Long teamId,
                                       @PathVariable Long memberId) {
        // 대상이 된 "이용자" 는 없다 — 지워지는 줄은 계정과 이어지지 않은 이름이다.
        // 그래서 targetUserId 는 null 이고, 기록이 가리키는 것은 팀과 그 줄이다.
        operatorGuard.requireForTeam(user, "명단 삭제", null, memberId, teamId);
        teamMemberService.deleteByOperator(teamId, memberId);
        return ResponseEntity.noContent().build();
    }
}
