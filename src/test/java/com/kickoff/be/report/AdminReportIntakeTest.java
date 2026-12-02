package com.kickoff.be.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.post.entity.MatchPost;
import com.kickoff.be.report.entity.Report;
import com.kickoff.be.report.entity.ReportSource;
import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.support.entity.SupportSender;
import com.kickoff.be.team.entity.Team;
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
 * 운영자의 신고 등록 (계약서 §7-2 「운영자 API」, v1.40.0).
 *
 * <b>왜 이 길이 필요한가.</b> 정보통신망법 제44조의2 는 이용자가 아닌 사람의 요청에도
 * 조치할 수 있어야 한다고 본다. 그런데 앱 안의 신고만 받으면, 문의 주소로 온 신고는
 * 신고함에 올릴 길이 없어 운영자가 DB 를 직접 고치는 수밖에 없다.
 *
 * <b>같은 표에 올리는 것이 이 기능의 핵심이다.</b> 조치·통지·이의 제기·보관 기간이
 * 앱 신고와 한 벌로 돌아야 한다 — 두 벌이면 반드시 어긋난다. 그래서 여기 테스트는
 * "등록된다"보다 <b>"등록한 건에 기존 조치가 그대로 도는가"</b>를 본다.
 */
class AdminReportIntakeTest extends IntegrationTestSupport {

    private User operator;
    private User author;
    private Team authorTeam;
    private MatchPost post;

    @BeforeEach
    void setUpTargets() {
        operator = createUser("operator@kickoff.test", "운영자", "010-9999-9999");
        author = createUser("author@example.com", "박작성", "010-2222-2222");
        authorTeam = createTeam(author, "FC 노을", "서울 송파구");
        post = createPost(authorTeam, "토요일 아침 상대 구합니다");
    }

    // ── 등록

    @Test
    @DisplayName("메일로 받은 신고를 등록하면 신고함에 OPEN 으로 올라온다")
    void emailIntakeAppearsInTheList() throws Exception {
        register("EMAIL", "DEFAMATION", "\"rightsHolder\":\"ME\",", "2026-11-27 메일 접수.")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber());

        admin(get("/api/admin/reports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].source").value("EMAIL"))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].targetType").value("POST"))
                // 신고자가 없는 건이라 신고자 수에 세지 않는다
                .andExpect(jsonPath("$.content[0].reporterCount").value(0));
    }

    /**
     * 신고자 칸과 상세 내용은 비고, 접수 메모는 상세에만 나온다 (계약서 §7-2).
     *
     * 대상 사본은 앱 신고와 똑같이 뜬다 — 운영자가 보는 것은 등록 시점의 그것이어야 한다.
     */
    @Test
    @DisplayName("상세에 접수 경로와 메모가 담기고 신고자는 비어 있다")
    void detailCarriesSourceAndNote() throws Exception {
        register("OPERATOR", "SPAM", "", "순찰 중 확인.").andExpect(status().isCreated());
        Long reportId = reportRepository.findAll().get(0).getId();

        admin(get("/api/admin/reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("OPERATOR"))
                .andExpect(jsonPath("$.operatorNote").value("순찰 중 확인."))
                .andExpect(jsonPath("$.reporter").doesNotExist())
                .andExpect(jsonPath("$.detail").doesNotExist())
                .andExpect(jsonPath("$.reported.nickname").value("박작성"))
                .andExpect(jsonPath("$.target.title").value("토요일 아침 상대 구합니다"));
    }

    /** 앱 신고에는 접수 메모가 없다 — 두 경로가 한 화면에서 구별돼야 한다. */
    @Test
    @DisplayName("앱 신고의 source 는 APP 이고 operatorNote 는 비어 있다")
    void appReportKeepsItsOwnShape() throws Exception {
        User reporter = createUser("reporter@example.com", "김신고", "010-1111-1111");
        createTeam(reporter, "FC 새벽", "서울 강서구");
        mockMvc.perform(post("/api/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(reporter))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetType":"POST","targetId":%d,"reason":"SPAM"}
                                """.formatted(post.getId())))
                .andExpect(status().isCreated());
        Long reportId = reportRepository.findAll().get(0).getId();

        admin(get("/api/admin/reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("APP"))
                .andExpect(jsonPath("$.operatorNote").doesNotExist())
                .andExpect(jsonPath("$.reporterCount").value(1));
    }

    // ── 거르는 것

    /**
     * 1:1 대화는 운영자가 당겨올 수 없다 (계약서 §7-2).
     *
     * <b>신고 화면의 전달 동의를 지키는 자리다.</b> 여기를 열면 운영자가 아무 방의 대화나
     * 사본으로 가져올 수 있고, 그러면 "운영자가 대화를 본다"는 동의를 받는 의미가 없어진다.
     */
    @Test
    @DisplayName("채팅 메시지는 등록할 수 없다")
    void chatMessageIsRejected() throws Exception {
        admin(post("/api/admin/reports")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"source":"EMAIL","targetType":"CHAT_MESSAGE","targetId":1,
                         "reason":"ABUSE"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(reportRepository.findAll()).isEmpty();
    }

    /** {@code APP} 은 앱 신고의 경로다 — 운영자가 앱 신고를 꾸며 낼 길을 두지 않는다. */
    @Test
    @DisplayName("source 가 APP 이면 거절한다")
    void appSourceIsRejected() throws Exception {
        register("APP", "SPAM", "", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(reportRepository.findAll()).isEmpty();
    }

    @Test
    @DisplayName("없는 대상이면 404 다")
    void missingTargetIsNotFound() throws Exception {
        admin(post("/api/admin/reports")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"source":"EMAIL","targetType":"POST","targetId":999999,
                         "reason":"SPAM"}
                        """))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("명예훼손인데 권리자를 안 적으면 거절한다")
    void defamationNeedsTheRightsHolder() throws Exception {
        register("EMAIL", "DEFAMATION", "", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // ── 운영자 인증과 접속기록

    @Test
    @DisplayName("운영자가 아니면 403, 세션이 없으면 401 이다")
    void onlyOperatorsWithASessionCanRegister() throws Exception {
        mockMvc.perform(post("/api/admin/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(author))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("EMAIL", "SPAM", "", null)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(operator))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("EMAIL", "SPAM", "", null)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("OPERATOR_SESSION_REQUIRED"));

        assertThat(reportRepository.findAll()).isEmpty();
    }

    /**
     * 접속기록에는 <b>만들어진 신고 id</b> 가 남는다 — 그러지 않으면 "무엇을 등록했는지"가
     * 기록에 없다. 한 번의 등록에 한 줄이어야 한다.
     */
    @Test
    @DisplayName("등록은 접속기록 한 줄로 남는다")
    void registrationIsAudited() throws Exception {
        register("EMAIL", "SPAM", "", null).andExpect(status().isCreated());
        Long reportId = reportRepository.findAll().get(0).getId();

        assertThat(auditLogRepository.findAll())
                .filteredOn(log -> "신고 등록".equals(log.getAction()))
                .singleElement()
                .satisfies(log -> {
                    assertThat(log.getOperatorUserId()).isEqualTo(operator.getId());
                    assertThat(log.getTargetId()).isEqualTo(reportId);
                });
    }

    // ── 등록한 건에 기존 조치가 그대로 돈다

    /**
     * <b>이 테스트가 기능의 뜻이다.</b> 등록만 되고 조치가 돌지 않으면 아무 쓸모가 없다.
     *
     * 함께 보는 것: 글이 실제로 가려지고, 게재자에게 통지가 가고, 그 문구가 신고를
     * 말하지 않는다(앱 안에 신고한 사람이 없는 건이다).
     */
    @Test
    @DisplayName("운영자 등록 건을 가리면 통지가 신고를 말하지 않는다")
    void operatorOnlyHideSaysNoReport() throws Exception {
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());
        Long reportId = reportRepository.findAll().get(0).getId();

        admin(post("/api/admin/reports/{id}/resolve", reportId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"HIDE\"}"))
                .andExpect(status().isOk());

        assertThat(postRepository.findById(post.getId()).orElseThrow()
                .getModeration().getStatus().name()).isEqualTo("HIDDEN");
        // 법무가 확인한 문안이다 (v1.40.1). <b>통째로 비교한다</b> — 한 조각만 보면
        // 뒤 문장이 "양쪽 의견을 확인한 뒤"로 되돌아가도 테스트가 통과한다(맞은편
        // 당사자가 없는 건이라 그 말이 들어가면 안 된다).
        String until = java.time.OffsetDateTime.now().plusDays(30)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy년 M월 d일"));
        assertThat(noticesTo(author))
                .singleElement()
                .satisfies(notice -> {
                    assertThat(notice).isEqualTo("회원님의 모집글이 운영 정책에 맞지 않는 "
                            + "것으로 보여 임시로 가려졌습니다(" + until + "까지, 최대 30일)."
                            + "\n사유: 스팸·광고·부적절한 내용"
                            + "\n이의가 있으면 " + until + "까지 이 고객센터로 알려 주세요. "
                            + "확인한 뒤 복원하거나 삭제합니다.");
                    assertThat(notice).doesNotContain("신고");
                });
    }

    /** 가려진 자리의 표시도 같은 갈림을 따른다 (계약서 §7-2). */
    @Test
    @DisplayName("운영자 등록 건으로 가려진 글의 410 문구는 운영 정책을 말한다")
    void hiddenSlotTextFollowsTheSource() throws Exception {
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());
        resolveHide();

        User stranger = createUser("stranger@example.com", "지나가는", "010-7777-7777");
        mockMvc.perform(get("/api/posts/{id}", post.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.message")
                        .value("운영 정책에 따라 임시로 가려진 게시물입니다."));
    }

    /**
     * 응답의 {@code moderation.byOperator} 가 410 문구와 같은 갈림을 들고 나간다
     * (계약서 §7-2, v1.40.2).
     *
     * <b>FE 가 그리는 자리가 있어서 필요한 값이다.</b> 리뷰의 자리 표시와 내 글·내 팀
     * 소개의 안내는 서버가 문장을 만들어 주지 않는다 — FE 가 이 값을 보고 가른다.
     */
    @Test
    @DisplayName("운영자 등록 건으로 가리면 moderation.byOperator 가 true 다")
    void moderationCarriesByOperator() throws Exception {
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());
        Long reportId = reportRepository.findAll().get(0).getId();
        resolveHide();

        // 작성자는 자기 글을 그대로 열 수 있다 — 거기 실려 나간다
        mockMvc.perform(get("/api/posts/{id}", post.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(author)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moderation.status").value("HIDDEN"))
                .andExpect(jsonPath("$.moderation.byOperator").value(true));

        // 신고 상세의 moderation 도 같은 값이다
        admin(get("/api/admin/reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moderation.byOperator").value(true));
    }

    /** 삭제는 경로를 가리지 않는다 (계약서 §7-2) — 삭제 문구에 신고가 없어서다. */
    @Test
    @DisplayName("삭제는 운영자 등록 건이어도 byOperator 가 false 다")
    void removalIsNeverByOperator() throws Exception {
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());
        Long reportId = reportRepository.findAll().get(0).getId();

        admin(post("/api/admin/reports/{id}/resolve", reportId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"REMOVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moderation.status").value("REMOVED"))
                .andExpect(jsonPath("$.moderation.byOperator").value(false));

        User stranger = createUser("stranger@example.com", "지나가는", "010-7777-7777");
        mockMvc.perform(get("/api/posts/{id}", post.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.message")
                        .value("운영 정책에 따라 삭제된 게시물입니다."));
    }

    /**
     * <b>메일 신고는 신고한 사람이 있는 건이다.</b> 앱 안에 계정이 없을 뿐이라, 문구를
     * 바꾸면 사실과 달라진다 — 그 사람은 신고를 했다.
     */
    @Test
    @DisplayName("메일 접수 건은 기존 신고 문구를 쓴다")
    void emailIntakeKeepsTheReportWording() throws Exception {
        register("EMAIL", "SPAM", "", null).andExpect(status().isCreated());
        resolveHide();

        assertThat(noticesTo(author))
                .singleElement()
                .satisfies(notice -> assertThat(notice).contains("신고가 접수되어"));
    }

    /** 섞여 있으면 기존 문구다 — 앱 신고가 하나라도 있으면 "신고가 접수되어"가 사실이다. */
    @Test
    @DisplayName("앱 신고와 섞이면 기존 문구를 쓴다")
    void mixedSourcesKeepTheReportWording() throws Exception {
        User reporter = createUser("reporter@example.com", "김신고", "010-1111-1111");
        createTeam(reporter, "FC 새벽", "서울 강서구");
        mockMvc.perform(post("/api/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(reporter))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetType":"POST","targetId":%d,"reason":"SPAM"}
                                """.formatted(post.getId())))
                .andExpect(status().isCreated());
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());

        resolveHide();

        assertThat(noticesTo(author))
                .anySatisfy(notice -> assertThat(notice).contains("신고가 접수되어"));
        mockMvc.perform(get("/api/posts/{id}", post.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(author)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moderation.byOperator").value(false));
    }

    // ── 자동 임시 가림

    /**
     * 운영자 등록 건은 자동 가림의 셈에 들어가지 않는다 (계약서 §7-2).
     *
     * <b>들어가면 실제 신고자 둘에서 가림이 걸린다.</b> 신고자 칸이 비어 있는 건들이
     * 한 명으로 묶여 세어지기 때문이다 — 운영자는 바로 조치하면 되므로 셈에서 뺀다.
     */
    @Test
    @DisplayName("운영자 등록 건 하나와 신고자 둘이면 자동으로 가려지지 않는다")
    void operatorReportsDoNotCountTowardAutoHide() throws Exception {
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());
        reportFrom("first@example.com", "첫번째", "010-3333-3333", "FC 하나");
        reportFrom("second@example.com", "두번째", "010-4444-4444", "FC 둘");

        assertThat(postRepository.findById(post.getId()).orElseThrow()
                .getModeration().getStatus())
                .as("신고자는 둘뿐이다 — 운영자 건이 셋째로 세어지면 안 된다")
                .isNull();
        assertThat(reportRepository.findAll())
                .filteredOn(Report::isAutoHidden)
                .isEmpty();
    }

    /** 셈에서 뺀다고 등록 자체가 막히는 것은 아니다 — 신고자 셋이면 그대로 가려진다. */
    @Test
    @DisplayName("신고자가 셋이면 운영자 건이 섞여 있어도 자동으로 가려진다")
    void realReportersStillTriggerAutoHide() throws Exception {
        register("OPERATOR", "SPAM", "", null).andExpect(status().isCreated());
        reportFrom("first@example.com", "첫번째", "010-3333-3333", "FC 하나");
        reportFrom("second@example.com", "두번째", "010-4444-4444", "FC 둘");
        reportFrom("third@example.com", "세번째", "010-5555-5555", "FC 셋");

        assertThat(postRepository.findById(post.getId()).orElseThrow()
                .getModeration().getStatus().name()).isEqualTo("HIDDEN");
    }

    /** 운영자 등록은 접수 자체로는 아무것도 하지 않는다 — 운영자 푸시도 없다. */
    @Test
    @DisplayName("등록만으로는 푸시가 나가지 않는다")
    void registrationSendsNoPush() throws Exception {
        pushClient.reset();

        register("EMAIL", "SPAM", "", null).andExpect(status().isCreated());

        assertThat(pushClient.sent()).isEmpty();
    }

    /** 앱 신고의 제한은 걸지 않는다 (계약서 §7-2) — 같은 대상에 여러 건을 올릴 수 있다. */
    @Test
    @DisplayName("같은 대상에 두 건을 등록할 수 있다")
    void duplicateIntakeIsAllowed() throws Exception {
        register("EMAIL", "SPAM", "", "첫 번째 메일.").andExpect(status().isCreated());
        register("EMAIL", "ABUSE", "", "두 번째 메일.").andExpect(status().isCreated());

        assertThat(reportRepository.findAll()).hasSize(2)
                .allSatisfy(report -> assertThat(report.getSource())
                        .isEqualTo(ReportSource.EMAIL));
    }

    // ── 헬퍼

    private ResultActions register(String source, String reason, String rightsHolderField,
                                   String note) throws Exception {
        return admin(post("/api/admin/reports")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(source, reason, rightsHolderField, note)));
    }

    private String body(String source, String reason, String rightsHolderField, String note) {
        return """
                {"source":"%s","targetType":"POST","targetId":%d,"reason":"%s",%s"note":%s}
                """.formatted(source, post.getId(), reason, rightsHolderField,
                note == null ? "null" : "\"" + note + "\"");
    }

    private void resolveHide() throws Exception {
        Long reportId = reportRepository.findAll().get(0).getId();
        admin(post("/api/admin/reports/{id}/resolve", reportId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"HIDE\"}"))
                .andExpect(status().isOk());
    }

    private void reportFrom(String email, String nickname, String phone, String teamName)
            throws Exception {
        User reporter = createUser(email, nickname, phone);
        createTeam(reporter, teamName, "서울 강서구");
        mockMvc.perform(post("/api/reports")
                        .header(HttpHeaders.AUTHORIZATION, bearer(reporter))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetType":"POST","targetId":%d,"reason":"SPAM"}
                                """.formatted(post.getId())))
                .andExpect(status().isCreated());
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
