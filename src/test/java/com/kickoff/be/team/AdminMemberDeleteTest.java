package com.kickoff.be.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.support.entity.SupportSender;
import com.kickoff.be.team.entity.Team;
import com.kickoff.be.team.entity.TeamMember;
import com.kickoff.be.user.entity.User;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 운영자의 명단 한 줄 삭제 (계약서 §7-2 「운영자 API」, v1.40.0).
 *
 * <b>왜 운영자 수단이 필요한가.</b> 팀원 명단은 감독이 손으로 적는 <b>다른 사람의
 * 이름</b>이다(§4-1 — 앱 계정과 이어지지 않는다). 가입한 적 없는 사람이 "내 이름을 빼
 * 달라"고 했는데 감독이 응하지 않으면, 그 사람에게는 더 할 수 있는 일이 없다 — 계정이
 * 없어서 스스로 지울 수도, 신고할 수도 없다. 그 막힌 자리를 여는 길이다.
 *
 * <b>신고 건을 만들지 않는다.</b> 명단에는 가림 상태가 없어 조치 네 가지 중 삭제만 뜻이
 * 있고, 성질이 신고가 아니라 삭제 요구다.
 */
class AdminMemberDeleteTest extends IntegrationTestSupport {

    private User operator;
    private User owner;
    private Team team;
    private TeamMember handwritten;

    @BeforeEach
    void setUpRoster() {
        operator = createUser("operator@kickoff.test", "운영자", "010-9999-9999");
        owner = createUser("owner@example.com", "김감독", "010-1111-1111");
        team = createTeam(owner, "FC 새벽", "서울 강서구");
        handwritten = addMember("이철수");
    }

    // ── 지워지는 것

    @Test
    @DisplayName("계정과 이어지지 않은 줄은 운영자가 지울 수 있다")
    void handwrittenRowIsDeleted() throws Exception {
        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                team.getId(), handwritten.getId()))
                .andExpect(status().isNoContent());

        assertThat(teamMemberRepository.findById(handwritten.getId())).isEmpty();
    }

    /**
     * 감독은 자기 팀 명단이 바뀐 것을 알아야 한다. <b>지워진 사람의 이름은 싣지 않는다</b>
     * — 이름을 빼 달라고 해서 지운 건인데 통지가 그 이름을 다시 적으면 지운 보람이 없다.
     */
    @Test
    @DisplayName("감독에게 통지가 가고 거기에 지워진 이름은 없다")
    void ownerIsNotifiedWithoutTheName() throws Exception {
        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                team.getId(), handwritten.getId()))
                .andExpect(status().isNoContent());

        assertThat(noticesTo(owner))
                .singleElement()
                .satisfies(notice -> {
                    assertThat(notice).contains("명단에서 한 줄을 삭제했습니다");
                    assertThat(notice).doesNotContain("이철수");
                });
    }

    /** 과거 스쿼드가 함께 사라지면 안 된다 — DB 가 그 자리를 비운다(ON DELETE SET NULL). */
    @Test
    @DisplayName("그 줄을 쓰던 스쿼드는 남는다")
    void squadSurvivesTheDeletion() throws Exception {
        mockMvc.perform(post("/api/teams/{teamId}/squads", team.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"지난 주 선발","formation":"F6_2_2_1",
                                 "slots":[{"memberId":%d},{},{},{},{},{}],"bench":[]}
                                """.formatted(handwritten.getId())))
                .andExpect(status().isCreated());

        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                team.getId(), handwritten.getId()))
                .andExpect(status().isNoContent());

        assertThat(squadRepository.findAll())
                .as("명단 한 줄을 지웠다고 지난 스쿼드가 사라지면 안 된다")
                .hasSize(1);
    }

    // ── 지워지지 않는 것

    /**
     * 가입한 사람의 줄은 지우지 않는다 (계약서 §7-2).
     *
     * 그 사람은 스스로 팀에서 나가거나 탈퇴할 수 있다. 이어진 줄을 지우는 것은 강퇴라서
     * 성질이 다르고, 운영자가 대신 할 일이 아니다.
     */
    @Test
    @DisplayName("계정과 이어진 줄은 409 다")
    void linkedRowIsRejected() throws Exception {
        TeamMember linked = joinedMember("member@example.com", "박팀원", "010-2222-2222");

        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                team.getId(), linked.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_HAS_ACCOUNT"));

        assertThat(teamMemberRepository.findById(linked.getId())).isPresent();
        assertThat(noticesTo(owner)).isEmpty();
    }

    @Test
    @DisplayName("없는 팀은 404 TEAM_NOT_FOUND 다")
    void missingTeamIsNotFound() throws Exception {
        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                999999L, handwritten.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    /** 남의 팀 줄을 자기 팀 경로로 지우는 길이 없어야 한다 — 그래서 teamId 로 함께 찾는다. */
    @Test
    @DisplayName("그 팀의 줄이 아니면 404 MEMBER_NOT_FOUND 다")
    void memberOfAnotherTeamIsNotFound() throws Exception {
        User other = createUser("other@example.com", "다른감독", "010-3333-3333");
        Team otherTeam = createTeam(other, "FC 노을", "서울 송파구");

        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                otherTeam.getId(), handwritten.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));

        assertThat(teamMemberRepository.findById(handwritten.getId())).isPresent();
    }

    // ── 운영자 인증과 접속기록

    @Test
    @DisplayName("운영자가 아니면 403, 세션이 없으면 401 이다")
    void onlyOperatorsWithASessionCanDelete() throws Exception {
        mockMvc.perform(delete("/api/admin/teams/{teamId}/members/{memberId}",
                        team.getId(), handwritten.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/teams/{teamId}/members/{memberId}",
                        team.getId(), handwritten.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(operator)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("OPERATOR_SESSION_REQUIRED"));

        assertThat(teamMemberRepository.findById(handwritten.getId())).isPresent();
    }

    /**
     * 기록에는 팀과 그 줄만 남는다 — <b>이름은 남기지 않는다</b> (계약서 §7-2).
     *
     * 팀을 함께 적는 이유: 줄은 지워지면 사라져서, 나중에 어느 팀의 일이었는지 되짚을
     * 길이 없다. 대상이 된 "이용자" 는 없다 — 계정과 이어지지 않은 이름이기 때문이다.
     */
    @Test
    @DisplayName("접속기록에 팀과 줄만 남는다")
    void deletionIsAudited() throws Exception {
        admin(delete("/api/admin/teams/{teamId}/members/{memberId}",
                team.getId(), handwritten.getId()))
                .andExpect(status().isNoContent());

        assertThat(auditLogRepository.findAll())
                .filteredOn(log -> "명단 삭제".equals(log.getAction()))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.getOperatorUserId()).isEqualTo(operator.getId());
                    assertThat(log.getTargetId()).isEqualTo(handwritten.getId());
                    assertThat(log.getTargetTeamId()).isEqualTo(team.getId());
                    assertThat(log.getTargetUserId()).isNull();
                });
    }

    // ── 헬퍼

    private TeamMember addMember(String name) {
        return transactionTemplate.execute(status -> teamMemberRepository.save(
                TeamMember.builder().team(team).name(name).build()));
    }

    /** 가입한 사람이 팀에 들어온 줄 — 이쪽은 운영자가 지우지 않는다. */
    private TeamMember joinedMember(String email, String nickname, String phone) {
        User user = createUser(email, nickname, phone);
        return transactionTemplate.execute(status -> teamMemberRepository.save(
                TeamMember.builder().team(team).name(nickname).user(user).build()));
    }

    private ResultActions admin(MockHttpServletRequestBuilder builder) throws Exception {
        return mockMvc.perform(builder
                .header(HttpHeaders.AUTHORIZATION, bearer(operator))
                .header(OperatorGuard.HEADER, operatorToken(operator)));
    }

    private List<String> noticesTo(User user) {
        return supportMessageRepository.findAll().stream()
                .filter(message -> message.getUser().getId().equals(user.getId()))
                .filter(message -> message.getSender() == SupportSender.NOTICE)
                .map(message -> message.getContent())
                .toList();
    }
}
