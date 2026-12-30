package com.kickoff.be.errorlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.common.RetentionCleanupJob;
import com.kickoff.be.errorlog.capture.CapturedError;
import com.kickoff.be.errorlog.capture.ErrorCollector;
import com.kickoff.be.errorlog.repository.ServerErrorDailyRepository;
import com.kickoff.be.errorlog.repository.ServerErrorGroupRepository;
import com.kickoff.be.errorlog.service.ErrorLogFlusher;
import com.kickoff.be.errorlog.service.ErrorLogStore;
import com.kickoff.be.operator.entity.OperatorAuditLog;
import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.user.entity.User;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 서버 오류 기록 — 수집에서 화면까지 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * 여기 나오는 오류·값은 전부 지어낸 것이다.
 */
class AdminErrorLogTest extends IntegrationTestSupport {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String SECRET = "735219";

    /** 테스트에서만 뜨는 컨트롤러 — 처리되지 않은 예외로 500 을 낸다. */
    @RestController
    static class BoomController {

        @GetMapping("/api/test-only/boom/{code}")
        String boom(@PathVariable String code) {
            throw new IllegalStateException("boom " + code);
        }
    }

    @TestConfiguration
    static class BoomConfig {

        @Bean
        BoomController boomController() {
            return new BoomController();
        }
    }

    @Autowired
    private ErrorLogFlusher flusher;
    @Autowired
    private ErrorLogStore store;
    @Autowired
    private ServerErrorGroupRepository groupRepository;
    @Autowired
    private ServerErrorDailyRepository dailyRepository;
    @Autowired
    private RetentionCleanupJob retention;

    private User operator;
    private User member;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        dailyRepository.deleteAll();
        groupRepository.deleteAll();
        ErrorCollector.global().clear();
        operator = createUser("operator@kickoff.test", "운영자", "010-9999-9999");
        member = createUser("kim@example.com", "김주장", "010-1111-1111");
        today = LocalDate.now(SEOUL);
    }

    // ───────────────────────── 문지기

    @Test
    @DisplayName("운영자가 아니면 쿼리가 틀려도 403 이고 감사 기록이 늘지 않는다")
    void nonOperatorIsRejectedFirst() throws Exception {
        long before = auditLogRepository.count();

        for (String query : List.of("", "?days=2&level=INFO&size=0")) {
            mockMvc.perform(get("/api/admin/errors" + query)
                            .header(HttpHeaders.AUTHORIZATION, bearer(member))
                            .header(OperatorGuard.HEADER, "anything"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }

        assertThat(auditLogRepository.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("열람은 「오류 기록 열람」으로 감사 기록에 남는다")
    void viewIsAudited() throws Exception {
        admin(get("/api/admin/errors")).andExpect(status().isOk());

        assertThat(auditLogRepository.findAll()).extracting(OperatorAuditLog::getAction)
                .contains("오류 기록 열람");
    }

    @Test
    @DisplayName("days·level·page·size 가 범위 밖이면 400 VALIDATION_FAILED 다")
    void validation() throws Exception {
        for (String query : List.of("days=0", "days=2", "days=31", "days=abc", "level=INFO",
                "level=error", "size=0", "size=101", "page=-1", "page=x")) {
            admin(errors(query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        for (String query : List.of("days=1", "days=7", "days=30", "level=ERROR", "level=WARN",
                "size=1", "size=100", "days=&level=&page=&size=")) {
            admin(errors(query)).andExpect(status().isOk());
        }
    }

    // ───────────────────────── 수집에서 화면까지

    /**
     * 처리되지 않은 예외로 500 이 나간 요청 — 경로 <b>패턴</b>만 남고, 주소에 든 값과 예외 메시지는
     * 저장된 행 어디에도 없다.
     */
    @Test
    @DisplayName("500 이 난 요청은 경로 패턴과 함께 한 종류로 남고, 값은 어디에도 없다")
    void unhandledExceptionIsRecorded() throws Exception {
        mockMvc.perform(get("/api/test-only/boom/{code}", SECRET)
                        .param("q", SECRET)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isInternalServerError());

        flusher.flush();

        ResultActions result = admin(errors("days=1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.groups.content", hasSize(1)))
                .andExpect(jsonPath("$.groups.content[0].level").value("ERROR"))
                .andExpect(jsonPath("$.groups.content[0].exceptionClass")
                        .value("java.lang.IllegalStateException"))
                .andExpect(jsonPath("$.groups.content[0].httpMethod").value("GET"))
                .andExpect(jsonPath("$.groups.content[0].route")
                        .value("/api/test-only/boom/{code}"))
                .andExpect(jsonPath("$.groups.content[0].logger")
                        .value("com.kickoff.be.common.ApiExceptionHandler"))
                .andExpect(jsonPath("$.groups.content[0].messageTemplate")
                        .value("처리되지 않은 예외"))
                .andExpect(jsonPath("$.groups.content[0].periodCount").value(1))
                .andExpect(jsonPath("$.groups.content[0].totalCount").value(1))
                .andExpect(jsonPath("$.summary.errorCount").value(1));
        assertThat((String) com.jayway.jsonpath.JsonPath.read(bodyOf(result),
                "$.groups.content[0].location"))
                .startsWith("com.kickoff.be.errorlog.AdminErrorLogTest$BoomController.boom:");
        assertThat(bodyOf(result)).doesNotContain(SECRET);
        assertThat(storedRows()).doesNotContain(SECRET);
    }

    // ───────────────────────── 합계·날짜·정렬

    @Test
    @DisplayName("합계·날짜별·종류 목록 — 0 으로 채우고, 수준은 목록만 거르며, 마지막 발생 순·같으면 id 순이다")
    void summaryDailyAndOrder() throws Exception {
        OffsetDateTime todayAt = at(today, 3);
        write(kind("0000000000000001", "ERROR"), todayAt, todayAt, todayAt);
        write(kind("0000000000000002", "ERROR"), todayAt);
        write(kind("0000000000000003", "WARN"),
                at(today.minusDays(5), 3), at(today.minusDays(1), 3), at(today.minusDays(1), 4));
        write(kind("0000000000000004", "ERROR"), at(today.minusDays(10), 3));
        store.write(new ErrorCollector.Snapshot(List.of(),
                Map.of(new ErrorCollector.Overflow(today, "ERROR"), 4L)));

        admin(errors("days=7")).andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7))
                .andExpect(jsonPath("$.summary.errorCount").value(3 + 1 + 4))
                .andExpect(jsonPath("$.summary.warnCount").value(3))
                .andExpect(jsonPath("$.summary.groupCount").value(3))
                .andExpect(jsonPath("$.summary.overflowCount").value(4))
                .andExpect(jsonPath("$.daily", hasSize(7)))
                .andExpect(jsonPath("$.daily[0].date").value(today.minusDays(6).toString()))
                .andExpect(jsonPath("$.daily[0].errorCount").value(0))
                .andExpect(jsonPath("$.daily[0].warnCount").value(0))
                .andExpect(jsonPath("$.daily[1].warnCount").value(1))
                .andExpect(jsonPath("$.daily[5].warnCount").value(2))
                .andExpect(jsonPath("$.daily[6].date").value(today.toString()))
                .andExpect(jsonPath("$.daily[6].errorCount").value(8))
                .andExpect(jsonPath("$.groups.content[*].id").value(org.hamcrest.Matchers.contains(
                        "0000000000000001", "0000000000000002", "0000000000000003")))
                .andExpect(jsonPath("$.groups.content[0].periodCount").value(3))
                .andExpect(jsonPath("$.groups.content[2].periodCount").value(3))
                .andExpect(jsonPath("$.groups.totalElements").value(3));

        // 수준은 목록만 거른다 — 합계·날짜별은 그대로다
        admin(errors("days=7&level=WARN"))
                .andExpect(jsonPath("$.groups.content[*].id")
                        .value(org.hamcrest.Matchers.contains("0000000000000003")))
                .andExpect(jsonPath("$.summary.errorCount").value(8));

        admin(errors("days=30"))
                .andExpect(jsonPath("$.daily", hasSize(30)))
                .andExpect(jsonPath("$.summary.groupCount").value(4))
                .andExpect(jsonPath("$.groups.content[3].id").value("0000000000000004"));

        admin(errors("days=1"))
                .andExpect(jsonPath("$.daily", hasSize(1)))
                .andExpect(jsonPath("$.groups.content", hasSize(2)));

        admin(errors("days=7&size=1&page=1"))
                .andExpect(jsonPath("$.groups.content[*].id")
                        .value(org.hamcrest.Matchers.contains("0000000000000002")))
                .andExpect(jsonPath("$.groups.totalPages").value(3))
                .andExpect(jsonPath("$.groups.last").value(false));
    }

    @Test
    @DisplayName("기록이 없으면 합계는 0, 날짜는 0 으로 채우고, 목록은 비어 있다")
    void empty() throws Exception {
        admin(errors("")).andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7))
                .andExpect(jsonPath("$.summary.errorCount").value(0))
                .andExpect(jsonPath("$.summary.overflowCount").value(0))
                .andExpect(jsonPath("$.daily", hasSize(7)))
                .andExpect(jsonPath("$.groups.content", hasSize(0)))
                .andExpect(jsonPath("$.groups.size").value(50))
                .andExpect(jsonPath("$.groups.last").value(true));
    }

    // ───────────────────────── 보관

    @Test
    @DisplayName("마지막 발생 뒤 90일이 지난 종류는 날짜별 건수와 함께 지우고, 날짜별 건수는 최근 90일치만 둔다")
    void retention() {
        write(kind("00000000000000e1", "ERROR"), at(today.minusDays(91), 3));
        write(kind("00000000000000e2", "ERROR"), at(today.minusDays(89), 3));
        write(kind("00000000000000e3", "WARN"),
                at(today.minusDays(95), 3), at(today.minusDays(90), 3),
                at(today.minusDays(89), 3), at(today, 3));

        retention.purgeExpiredRecords();

        assertThat(groupRepository.findAll())
                .extracting(group -> group.getId())
                .containsExactlyInAnyOrder("00000000000000e2", "00000000000000e3");
        assertThat(dailyRepository.findAll().stream()
                .map(daily -> daily.getGroupId() + "@" + daily.getDay()).toList())
                .containsExactlyInAnyOrder(
                        "00000000000000e2@" + today.minusDays(89),
                        "00000000000000e3@" + today.minusDays(89),
                        "00000000000000e3@" + today);
        // 누적 건수는 날짜별 건수를 지워도 그대로다
        assertThat(groupRepository.findById("00000000000000e3").orElseThrow().getTotalCount())
                .isEqualTo(4);
    }

    // ───────────────────────── 거푸집

    private ResultActions admin(MockHttpServletRequestBuilder builder) throws Exception {
        return mockMvc.perform(builder
                .header(HttpHeaders.AUTHORIZATION, bearer(operator))
                .header(OperatorGuard.HEADER, operatorToken(operator)));
    }

    private static MockHttpServletRequestBuilder errors(String query) {
        MockHttpServletRequestBuilder builder = get("/api/admin/errors");
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                builder.param(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return builder;
    }

    private static OffsetDateTime at(LocalDate day, int hour) {
        return day.atTime(LocalTime.of(hour, 0)).atZone(SEOUL).toOffsetDateTime();
    }

    private static CapturedError kind(String id, String level) {
        return new CapturedError(id, level, null, List.of(), null, List.of(),
                "com.kickoff.be.errorlog.FakeJob", "지어낸 문장 {}", null, null,
                OffsetDateTime.now(SEOUL), "test");
    }

    private void write(CapturedError kind, OffsetDateTime... occurrences) {
        ErrorCollector collector = new ErrorCollector();
        for (OffsetDateTime occurredAt : occurrences) {
            collector.record(new CapturedError(kind.id(), kind.level(), kind.exceptionClass(),
                    kind.causeClasses(), kind.location(), kind.frames(), kind.logger(),
                    kind.messageTemplate(), kind.httpMethod(), kind.route(), occurredAt,
                    kind.version()));
        }
        store.write(collector.drain());
    }

    /** 두 표의 모든 칸을 이어 붙인 것 — 값이 저장되지 않았는지 볼 때 쓴다. */
    @SuppressWarnings("unchecked")
    private String storedRows() {
        return ((List<Object[]>) entityManager
                .createNativeQuery("select * from server_error_groups").getResultList())
                .stream().map(Arrays::toString).collect(Collectors.joining("\n"))
                + ((List<Object[]>) entityManager
                .createNativeQuery("select * from server_error_daily").getResultList())
                .stream().map(Arrays::toString).collect(Collectors.joining("\n"));
    }
}
