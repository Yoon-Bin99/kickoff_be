package com.kickoff.be.errorlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import com.kickoff.be.errorlog.capture.CapturedError;
import com.kickoff.be.errorlog.capture.ErrorCaptureAppender;
import com.kickoff.be.errorlog.capture.ErrorCollector;
import com.kickoff.be.errorlog.service.ErrorLogFlusher;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 로그를 무엇으로 바꾸어 남기는지 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * 스프링 없이 진짜 logback 로거에 appender 를 붙이고 로그를 남겨 본다. 여기 나오는 값과 문장은 전부
 * 지어낸 것이다.
 */
class ErrorCaptureTest {

    /** 예외 메시지·로그 인자·실제 주소에 일부러 넣는 값. 어디에도 남으면 안 된다. */
    private static final String SECRET = "FAKE-VALUE-7731";

    private static final String OUR_LOGGER = "com.kickoff.be.errorlog.FakeService";
    private static final String LIBRARY_LOGGER = "org.example.jdbc.FakeExceptionHelper";

    private ErrorCollector collector;
    private ErrorCaptureAppender appender;
    private Logger root;

    @BeforeEach
    void attach() {
        collector = new ErrorCollector();
        appender = new ErrorCaptureAppender(collector);
        appender.setName("TEST_ERROR_CAPTURE");
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        appender.setContext(context);
        appender.start();
        root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.addAppender(appender);
    }

    @AfterEach
    void detach() {
        root.detachAppender(appender);
        appender.stop();
        RequestContextHolder.resetRequestAttributes();
    }

    // ───────────────────────── 값이 남지 않는다

    @Test
    @DisplayName("예외 메시지·원인 메시지·로그 인자에 넣은 값은 어디에도 남지 않는다")
    void valuesNeverStored() {
        Exception thrown = new IllegalStateException("outer " + SECRET,
                new IOException("inner " + SECRET));
        LoggerFactory.getLogger(OUR_LOGGER).error("처리 실패 — {}", SECRET, thrown);

        CapturedError captured = only();
        assertThat(captured.toString()).doesNotContain(SECRET);
        assertThat(captured.messageTemplate()).isEqualTo("처리 실패 — {}");
        assertThat(captured.exceptionClass()).isEqualTo("java.lang.IllegalStateException");
        assertThat(captured.causeClasses()).containsExactly("java.io.IOException");
        assertThat(captured.location())
                .startsWith("com.kickoff.be.errorlog.ErrorCaptureTest.valuesNeverStored:");
        assertThat(captured.id()).matches("[0-9a-f]{16}");
    }

    @Test
    @DisplayName("라이브러리 로그는 틀에도 값이 들어 있을 수 있어 messageTemplate 이 null 이다")
    void libraryTemplateIsDropped() {
        LoggerFactory.getLogger(LIBRARY_LOGGER)
                .error("duplicate key (phone)=(" + SECRET + ")");

        CapturedError captured = only();
        assertThat(captured.messageTemplate()).isNull();
        assertThat(captured.logger()).isEqualTo(LIBRARY_LOGGER);
        assertThat(captured.level()).isEqualTo("ERROR");
        assertThat(captured.toString()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("WARN 은 우리 코드의 것만, INFO 는 아무것도 남지 않는다")
    void levels() {
        LoggerFactory.getLogger(LIBRARY_LOGGER).warn("라이브러리 안내");
        LoggerFactory.getLogger(OUR_LOGGER).info("평범한 안내");
        assertThat(collector.size()).isZero();

        LoggerFactory.getLogger(OUR_LOGGER).warn("외부 호출 실패 — {}", "HTTP 500");
        CapturedError captured = only();
        assertThat(captured.level()).isEqualTo("WARN");
        assertThat(captured.exceptionClass()).isNull();
        // 예외가 없으면 로그를 남긴 자리가 위치다
        assertThat(captured.location())
                .startsWith("com.kickoff.be.errorlog.ErrorCaptureTest.levels:");
    }

    // ───────────────────────── 경로 패턴

    @Test
    @DisplayName("요청 중이면 메서드와 경로 패턴만 — 번호가 든 실제 주소와 쿼리는 남지 않는다")
    void routePatternOnly() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/teams/" + SECRET);
        request.setQueryString("q=" + SECRET);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/teams/{teamId}");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        LoggerFactory.getLogger(OUR_LOGGER).error("처리되지 않은 예외", new IllegalStateException());

        CapturedError captured = only();
        assertThat(captured.httpMethod()).isEqualTo("GET");
        assertThat(captured.route()).isEqualTo("/api/teams/{teamId}");
        assertThat(captured.toString()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("경로가 정해지기 전이면 route 는 비고, 실제 주소로 대신하지 않는다")
    void noPatternMeansNoRoute() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(
                new MockHttpServletRequest("POST", "/api/teams/" + SECRET)));

        LoggerFactory.getLogger(OUR_LOGGER).error("처리되지 않은 예외", new IllegalStateException());

        CapturedError captured = only();
        assertThat(captured.httpMethod()).isEqualTo("POST");
        assertThat(captured.route()).isNull();
        assertThat(captured.toString()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("표준이 아닌 메서드 글자는 남기지 않는다")
    void nonStandardMethodIsDropped() {
        MockHttpServletRequest request = new MockHttpServletRequest(SECRET, "/api/teams/1");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/teams/{teamId}");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        LoggerFactory.getLogger(OUR_LOGGER).error("처리되지 않은 예외", new IllegalStateException());

        CapturedError captured = only();
        assertThat(captured.httpMethod()).isNull();
        assertThat(captured.route()).isEqualTo("/api/teams/{teamId}");
        assertThat(captured.toString()).doesNotContain(SECRET);
    }

    // ───────────────────────── 묶는 기준

    @Test
    @DisplayName("같은 메서드에서 줄만 다르면 같은 종류다 — 위치는 마지막 줄 번호를 보인다")
    void sameMethodDifferentLineIsOneKind() {
        org.slf4j.Logger logger = LoggerFactory.getLogger(OUR_LOGGER);
        logger.error("처리되지 않은 예외", failure(true));
        logger.error("처리되지 않은 예외", failure(false));

        List<ErrorCollector.Pending> kinds = collector.drain().groups();
        assertThat(kinds).hasSize(1);
        assertThat(kinds.get(0).count()).isEqualTo(2);
        assertThat(kinds.get(0).latest().location())
                .isEqualTo("com.kickoff.be.errorlog.ErrorCaptureTest.failure:" + lineOfLateFailure());
    }

    @Test
    @DisplayName("가장 안쪽 원인 클래스가 다르면 다른 종류다")
    void differentCauseIsAnotherKind() {
        org.slf4j.Logger logger = LoggerFactory.getLogger(OUR_LOGGER);
        logger.error("처리되지 않은 예외", wrapped(new IOException()));
        logger.error("처리되지 않은 예외", wrapped(new TimeoutException()));
        logger.error("처리되지 않은 예외", wrapped(new IOException()));

        List<ErrorCollector.Pending> kinds = collector.drain().groups();
        assertThat(kinds).hasSize(2);
        assertThat(kinds).extracting(kind -> kind.latest().causeClasses().get(0))
                .containsExactlyInAnyOrder("java.io.IOException",
                        "java.util.concurrent.TimeoutException");
    }

    @Test
    @DisplayName("예외 없는 로그는 틀로 묶는다 — 인자가 달라도 같은 종류다")
    void noExceptionGroupsByTemplate() {
        org.slf4j.Logger logger = LoggerFactory.getLogger(OUR_LOGGER);
        logger.warn("외부 호출 실패 — {}", "HTTP 500");
        logger.warn("외부 호출 실패 — {}", "HTTP 503");
        logger.warn("다른 문장 — {}", "HTTP 500");

        assertThat(collector.drain().groups()).hasSize(2);
    }

    // ───────────────────────── 상한과 되먹임

    @Test
    @DisplayName("종류가 상한을 넘으면 새 종류는 묶지 않고 건수만 센다")
    void overflowBeyondLimit() {
        for (int i = 0; i <= ErrorCollector.MAX_KINDS; i++) {
            collector.record(sample(String.format("%016x", i)));
        }
        ErrorCollector.Snapshot snapshot = collector.drain();
        assertThat(snapshot.groups()).hasSize(ErrorCollector.MAX_KINDS);
        assertThat(snapshot.overflow().values()).containsExactly(1L);
    }

    @Test
    @DisplayName("반영 중인 스레드가 남긴 ERROR 는 기록되지 않는다")
    void suppressedThreadIsIgnored() {
        ErrorCollector.runSuppressed(() -> LoggerFactory.getLogger(LIBRARY_LOGGER)
                .error("반영 중 오류", new IllegalStateException()));

        assertThat(collector.size()).isZero();
    }

    @Test
    @DisplayName("반영이 실패해도 예외가 밖으로 나가지 않고, 그때 난 ERROR 는 기록되지 않으며, 모은 것은 되돌아온다")
    void failedFlushIsSilentAndRestores() {
        ErrorCollector global = ErrorCollector.global();
        ErrorCaptureAppender globalAppender = new ErrorCaptureAppender(global);
        globalAppender.setName("TEST_GLOBAL_CAPTURE");
        globalAppender.setContext(root.getLoggerContext());
        globalAppender.start();
        root.addAppender(globalAppender);
        try {
            global.clear();
            global.record(sample("00000000000000aa"));
            ErrorLogFlusher flusher = new ErrorLogFlusher(snapshot -> {
                LoggerFactory.getLogger(LIBRARY_LOGGER)
                        .error("저장소에 닿지 못했다", new IllegalStateException());
                throw new IllegalStateException("저장 실패");
            });

            assertThatCode(flusher::flush).doesNotThrowAnyException();

            List<ErrorCollector.Pending> kinds = global.drain().groups();
            assertThat(kinds).extracting(kind -> kind.latest().id())
                    .containsExactly("00000000000000aa");
        } finally {
            root.detachAppender(globalAppender);
            globalAppender.stop();
            global.clear();
        }
    }

    // ───────────────────────── 거푸집

    private CapturedError only() {
        List<ErrorCollector.Pending> kinds = collector.drain().groups();
        assertThat(kinds).hasSize(1);
        return kinds.get(0).latest();
    }

    /** 같은 메서드 안의 두 줄에서 예외를 만든다 — 줄 번호만 다르다. */
    private static IllegalStateException failure(boolean early) {
        if (early) {
            return new IllegalStateException("early");
        }
        return new IllegalStateException("late");
    }

    private static int lineOfLateFailure() {
        return failure(false).getStackTrace()[0].getLineNumber();
    }

    private static IllegalStateException wrapped(Exception cause) {
        return new IllegalStateException("wrapped", cause);
    }

    private static CapturedError sample(String id) {
        return new CapturedError(id, "ERROR", "java.lang.IllegalStateException", List.of(),
                null, List.of(), OUR_LOGGER, "처리되지 않은 예외", null, null,
                OffsetDateTime.now(), null);
    }
}
