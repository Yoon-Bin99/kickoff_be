package com.kickoff.be.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.kickoff.be.admin.service.AdminDashboardService;
import com.kickoff.be.matchrequest.entity.MatchRequest;
import com.kickoff.be.operator.entity.OperatorAuditLog;
import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.post.entity.MatchPost;
import com.kickoff.be.report.entity.Report;
import com.kickoff.be.report.entity.ReportReason;
import com.kickoff.be.report.entity.ReportTargetType;
import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.support.entity.SupportMessage;
import com.kickoff.be.support.entity.SupportRoom;
import com.kickoff.be.support.entity.SupportSender;
import com.kickoff.be.team.entity.Team;
import com.kickoff.be.user.entity.User;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 관리자 페이지 — 대시보드·감사 기록·시스템 상태 (계약서 §7-3, v1.42.0~v1.42.2).
 */
class AdminPageTest extends IntegrationTestSupport {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Autowired
    private AdminDashboardService dashboardService;

    private User operator;
    private User member;

    @BeforeEach
    void setUpAccounts() {
        operator = createUser("operator@kickoff.test", "운영자", "010-9999-9999");
        member = createUser("kim@example.com", "김주장", "010-1111-1111");
        // 앞 테스트가 센 숫자를 60초 동안 들고 있으므로 비운다.
        ReflectionTestUtils.invokeMethod(dashboardService, "evict");
    }

    // ───────────────────────── 문지기 (법무 검토 반영)

    /**
     * 운영자가 아닌 계정은 접속기록이 남기 <b>전에</b> 403 으로 끝나야 한다 — 그래야 일반
     * 이용자의 IP 가 접속기록에 1년씩 쌓이지 않는다. 형식이 틀린 값을 줘도 400 이 아니라 403 이다.
     */
    @Test
    @DisplayName("운영자가 아니면 세 API 모두 403 이고 감사 기록이 한 줄도 늘지 않는다")
    void nonOperatorIsRejectedWithoutAuditRow() throws Exception {
        long before = auditLogRepository.count();

        for (String path : List.of("/api/admin/dashboard", "/api/admin/system",
                "/api/admin/audit-logs", "/api/admin/audit-logs?size=0&from=bad")) {
            mockMvc.perform(get(path)
                            .header(HttpHeaders.AUTHORIZATION, bearer(member))
                            .header(OperatorGuard.HEADER, "anything"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }

        assertThat(auditLogRepository.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("운영자 세션이 없으면 401 OPERATOR_SESSION_REQUIRED 다")
    void operatorWithoutSession() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, bearer(operator)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("OPERATOR_SESSION_REQUIRED"));
    }

    @Test
    @DisplayName("세 API 의 열람이 표의 문구 그대로 감사 기록에 남는다")
    void viewsAreAudited() throws Exception {
        admin(get("/api/admin/dashboard")).andExpect(status().isOk());
        admin(get("/api/admin/audit-logs")).andExpect(status().isOk());
        admin(get("/api/admin/system")).andExpect(status().isOk());

        assertThat(auditLogRepository.findAll()).extracting(OperatorAuditLog::getAction)
                .contains("대시보드 열람", "감사 기록 열람", "시스템 상태 열람");
        assertThat(auditLogRepository.findAll())
                .filteredOn(log -> log.getAction().endsWith("열람"))
                .allSatisfy(log -> {
                    assertThat(log.getOperatorUserId()).isEqualTo(operator.getId());
                    assertThat(log.getTargetUserId()).isNull();
                    assertThat(log.getTargetId()).isNull();
                });
    }

    // ───────────────────────── 대시보드

    @Test
    @DisplayName("합계·기간·처리할 일·지역을 센다 — 가려진 글과 지난 글은 모집 중이 아니다")
    void dashboardCounts() throws Exception {
        OffsetDateTime now = OffsetDateTime.now();
        Team mapo = createTeam(member, "마포 유나이티드", "서울 마포구");
        User other = createUser("park@example.com", "박감독", "010-2222-2222");
        Team mapo2 = createTeam(other, "마포 FC", "서울 마포구");
        User third = createUser("lee@example.com", "이감독", "010-3333-3333");
        Team gangseo = createTeam(third, "강서 킥커스", "서울 강서구");

        MatchPost open = createPost(mapo, "토요일 친선전");
        createPost(mapo2, "일요일 친선전");
        MatchPost hidden = createPost(gangseo, "가려진 글");
        hidden.hide(now.minusDays(27)); // 기한이 3일 남은 임시 가림
        postRepository.save(hidden);
        createPost(gangseo, "지난 경기", now.minusDays(1), false);

        MatchRequest accepted = acceptedRequest(open, gangseo);
        assertThat(accepted.getAcceptedAt()).isNotNull();
        pendingRequest(createPost(mapo, "평일 경기"), mapo2);

        reportRepository.save(report(ReportTargetType.POST, hidden.getId()));
        Report autoHidden = report(ReportTargetType.POST, hidden.getId());
        autoHidden.markAutoHidden();
        reportRepository.save(autoHidden);

        supportRoomRepository.save(waitingRoom(member));
        supportMessageRepository.save(message(member, SupportSender.USER, "문의"));
        supportMessageRepository.save(message(member, SupportSender.AI, "답"));
        supportMessageRepository.save(message(member, SupportSender.USER, "운영자 연결 부탁"));

        other.suspendUntil(now.plusDays(3));
        userRepository.save(other);

        ResultActions result = admin(get("/api/admin/dashboard")).andExpect(status().isOk());
        String body = bodyOf(result);
        result.andExpect(jsonPath("$.totals.users").value(4))
                .andExpect(jsonPath("$.totals.teams").value(3))
                .andExpect(jsonPath("$.totals.posts").value(5))
                // 열린 글: 일요일·평일. 성사된 토요일·가려진 글·지난 글은 빠진다.
                .andExpect(jsonPath("$.totals.openPosts").value(2))
                .andExpect(jsonPath("$.totals.matches").value(1))
                .andExpect(jsonPath("$.periods.today.newUsers").value(4))
                .andExpect(jsonPath("$.periods.today.newTeams").value(3))
                .andExpect(jsonPath("$.periods.today.newPosts").value(5))
                .andExpect(jsonPath("$.periods.today.matches").value(1))
                .andExpect(jsonPath("$.periods.today.reports").value(2))
                // 이용자가 보낸 것만 — AI 의 답은 세지 않는다
                .andExpect(jsonPath("$.periods.today.supportMessages").value(2))
                .andExpect(jsonPath("$.periods.last30Days.newUsers").value(4))
                .andExpect(jsonPath("$.todo.openReports").value(1))
                .andExpect(jsonPath("$.todo.tempHiddenReports").value(1))
                .andExpect(jsonPath("$.todo.hideExpiringSoon").value(2))
                .andExpect(jsonPath("$.todo.supportWaiting").value(1))
                .andExpect(jsonPath("$.todo.suspendedUsers").value(1))
                .andExpect(jsonPath("$.daily", hasSize(30)))
                .andExpect(jsonPath("$.daily[29].date")
                        .value(LocalDate.now(SEOUL).toString()))
                .andExpect(jsonPath("$.daily[29].newUsers").value(4))
                .andExpect(jsonPath("$.daily[29].matches").value(1))
                .andExpect(jsonPath("$.daily[0].date")
                        .value(LocalDate.now(SEOUL).minusDays(29).toString()))
                .andExpect(jsonPath("$.daily[0].newUsers").value(0))
                .andExpect(jsonPath("$.regions", hasSize(2)))
                .andExpect(jsonPath("$.regions[0].region").value("서울 마포구"))
                .andExpect(jsonPath("$.regions[0].teams").value(2))
                .andExpect(jsonPath("$.regions[0].openPosts").value(2))
                .andExpect(jsonPath("$.regions[1].region").value("서울 강서구"))
                .andExpect(jsonPath("$.regions[1].openPosts").value(0));

        // 개인을 알아볼 값은 없다 (계약서 §7-3)
        assertThat(body).doesNotContain("김주장", "kim@example.com", "010-1111-1111",
                "토요일 친선전", "운영자 연결 부탁");
    }

    @Test
    @DisplayName("지역은 팀이 많은 순, 같으면 모집 중인 글이 많은 순, 그다음 이름순이고 최대 10개다")
    void regionOrder() throws Exception {
        for (int i = 0; i < 12; i++) {
            User owner = createUser("owner" + i + "@example.com", "감독" + i,
                    "010-5555-%04d".formatted(i));
            Team team = createTeam(owner, "팀" + i, "지역" + (char) ('가' + i));
            if (i == 5) {
                createPost(team, "열린 글");
            }
        }
        User extra = createUser("extra@example.com", "추가", "010-6666-0000");
        createTeam(extra, "두 번째 팀", "지역" + (char) ('가' + 11));

        admin(get("/api/admin/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.regions", hasSize(10)))
                .andExpect(jsonPath("$.regions[0].region").value("지역" + (char) ('가' + 11)))
                .andExpect(jsonPath("$.regions[1].region").value("지역" + (char) ('가' + 5)))
                .andExpect(jsonPath("$.regions[2].region").value("지역가"))
                .andExpect(jsonPath("$.regions[3].region").value("지역" + (char) ('가' + 1)));
    }

    @Test
    @DisplayName("데이터가 없으면 숫자는 0 이고 지역은 빈 배열이다")
    void emptyDashboard() throws Exception {
        admin(get("/api/admin/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.teams").value(0))
                .andExpect(jsonPath("$.periods.last7Days.reports").value(0))
                .andExpect(jsonPath("$.daily", hasSize(30)))
                .andExpect(jsonPath("$.regions", hasSize(0)));
    }

    // ───────────────────────── 감사 기록

    @Test
    @DisplayName("감사 기록은 최신순이고 운영자 별명을 붙이며 대상은 번호로만 내린다")
    void auditLogList() throws Exception {
        operatorGuard.record(operator, "신고 열람", member.getId(), 31L);
        operatorGuard.record(null, "운영자 세션 실패", null, null);

        ResultActions result = admin(logs("action=신고 열람"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].action").value("신고 열람"))
                .andExpect(jsonPath("$.content[0].operatorUserId").value(operator.getId()))
                .andExpect(jsonPath("$.content[0].operatorNickname").value("운영자"))
                .andExpect(jsonPath("$.content[0].targetUserId").value(member.getId()))
                .andExpect(jsonPath("$.content[0].targetId").value(31))
                .andExpect(jsonPath("$.content[0].targetTeamId").value(nullValue()))
                .andExpect(jsonPath("$.size").value(50));
        assertThat(bodyOf(result)).doesNotContain("김주장");

        admin(logs("action=운영자 세션 실패"))
                .andExpect(jsonPath("$.content[0].operatorUserId").value(nullValue()))
                .andExpect(jsonPath("$.content[0].operatorNickname").value(nullValue()));

        // 최신순 — 방금 남은 "감사 기록 열람"이 맨 앞이다
        String all = bodyOf(admin(logs("size=100")));
        List<String> actions = JsonPath.read(all, "$.content[*].action");
        assertThat(actions.get(0)).isEqualTo("감사 기록 열람");
        List<Integer> ids = JsonPath.read(all, "$.content[*].id");
        assertThat(ids).isSortedAccordingTo((a, b) -> Integer.compare(b, a));
    }

    @Test
    @DisplayName("운영자·날짜로 거르고, 목록 밖의 문구는 400 이 아니라 빈 결과다")
    void auditLogFilters() throws Exception {
        operatorGuard.record(operator, "신고 열람", null, 1L);
        String today = LocalDate.now(SEOUL).toString();
        String yesterday = LocalDate.now(SEOUL).minusDays(1).toString();

        admin(logs("action=없는 문구"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));
        admin(logs("action=신고 열람&operatorUserId=" + member.getId()))
                .andExpect(jsonPath("$.content", hasSize(0)));
        admin(logs("action=신고 열람&operatorUserId=" + operator.getId()))
                .andExpect(jsonPath("$.content", hasSize(1)));
        // 양 끝 포함
        admin(logs("action=신고 열람&from=" + today + "&to=" + today))
                .andExpect(jsonPath("$.content", hasSize(1)));
        admin(logs("action=신고 열람&to=" + yesterday))
                .andExpect(jsonPath("$.content", hasSize(0)));
        admin(logs("action=신고 열람&from=" + today))
                .andExpect(jsonPath("$.content", hasSize(1)));
        // 빈 값은 생략과 같다
        admin(logs("action=&operatorUserId=&from=&to="))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("size 범위 밖·날짜 형식 오류·from 이 to 보다 늦으면 400 VALIDATION_FAILED 다")
    void auditLogValidation() throws Exception {
        String today = LocalDate.now(SEOUL).toString();
        String yesterday = LocalDate.now(SEOUL).minusDays(1).toString();
        for (String query : List.of("size=0", "size=101", "size=abc", "page=-1",
                "from=2026-1-5", "to=2026/12/28", "operatorUserId=x",
                "from=" + today + "&to=" + yesterday)) {
            admin(logs(query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        admin(logs("size=1")).andExpect(status().isOk());
        admin(logs("size=100")).andExpect(status().isOk());
    }

    // ───────────────────────── 시스템 상태

    @Test
    @DisplayName("시스템 상태는 서버·스위치·연동 10개·채팅 전달·날씨를 싣는다")
    void systemStatus() throws Exception {
        admin(get("/api/admin/system")).andExpect(status().isOk())
                .andExpect(jsonPath("$.server.profile").value("test"))
                .andExpect(jsonPath("$.server.dbMigration").value("36"))
                .andExpect(jsonPath("$.server.version").value(nullValue()))
                .andExpect(jsonPath("$.server.uptimeSeconds").isNumber())
                .andExpect(jsonPath("$.switches.sms").value(true))
                .andExpect(jsonPath("$.switches.push").value(true))
                .andExpect(jsonPath("$.switches.seedData").value(false))
                .andExpect(jsonPath("$.switches.adminAccountDeletion").value(false))
                .andExpect(jsonPath("$.integrations", hasSize(10)))
                .andExpect(jsonPath("$.integrations[*].key").value(org.hamcrest.Matchers.contains(
                        "KAKAO_LOGIN", "NAVER_LOGIN", "KAKAO_PLACE", "KAKAO_HOLIDAY",
                        "KMA_WEATHER", "SMS", "EMAIL", "AI_SUPPORT", "OPERATOR_TOTP",
                        "CHAT_INTERNAL")))
                .andExpect(jsonPath("$.integrations[7].configured").value(true))
                .andExpect(jsonPath("$.integrations[8].configured").value(true))
                .andExpect(jsonPath("$.integrations[9].configured").value(true))
                .andExpect(jsonPath("$.integrations[4].configured").value(false))
                .andExpect(jsonPath("$.chat.outboxPending").value(0))
                .andExpect(jsonPath("$.chat.oldestPendingAt").value(nullValue()))
                .andExpect(jsonPath("$.weather.configured").value(false));
    }

    // ───────────────────────── 거푸집

    private ResultActions admin(MockHttpServletRequestBuilder builder) throws Exception {
        return mockMvc.perform(builder
                .header(HttpHeaders.AUTHORIZATION, bearer(operator))
                .header(OperatorGuard.HEADER, operatorToken(operator)));
    }

    /** 감사 기록 조회. {@code k=v&k=v} 를 받아 파라미터로 하나씩 싣는다(한글·공백을 그대로 넘기려고). */
    private static MockHttpServletRequestBuilder logs(String query) {
        MockHttpServletRequestBuilder builder = get("/api/admin/audit-logs");
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            builder.param(pair.substring(0, eq), pair.substring(eq + 1));
        }
        return builder;
    }

    private Report report(ReportTargetType type, Long targetId) {
        return Report.builder()
                .reporterUserId(member.getId())
                .targetType(type)
                .targetId(targetId)
                .reason(ReportReason.ABUSE)
                .detail("신고 내용")
                .build();
    }

    private static SupportRoom waitingRoom(User user) {
        SupportRoom room = SupportRoom.builder().user(user).build();
        room.escalate();
        return room;
    }

    private static SupportMessage message(User user, SupportSender sender, String content) {
        return SupportMessage.builder().user(user).sender(sender).content(content).build();
    }
}
