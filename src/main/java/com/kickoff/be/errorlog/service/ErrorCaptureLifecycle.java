package com.kickoff.be.errorlog.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import com.kickoff.be.errorlog.capture.ErrorCaptureAppender;
import com.kickoff.be.errorlog.capture.ErrorCollector;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 오류 기록 appender 를 붙이고 뗀다 (계약서 §7-3 「서버 오류 기록」).
 *
 * <b>설정 파일이 아니라 코드로 붙이는 이유.</b> logback 설정 파일을 새로 두면 스프링 부트가 지금
 * 만들어 주는 로그 파일 형식·회전 설정이 미묘하게 달라질 수 있다. 대신 스프링 부트는 컨텍스트를
 * 띄울 때마다 logback 을 초기화하므로, 컨텍스트가 뜰 때마다 같은 이름으로 다시 붙인다(이미 있으면
 * 그대로 둔다). 테스트처럼 한 JVM 에서 컨텍스트가 여럿 뜨는 경우를 위해 몇 개가 붙여 두었는지 센다.
 *
 * <b>시점.</b> 웹 서버보다 먼저 붙고 웹 서버가 멈춘 뒤에 뗀다 — 첫 요청부터 마지막 요청까지 잡고,
 * 떼기 전에 남은 것을 한 번 반영한다. 서버가 다 뜨기 전에 난 오류는 잡히지 않는다(계약서에 적힌
 * 그대로 — 그때는 서버 로그를 본다).
 */
@Component
public class ErrorCaptureLifecycle implements SmartLifecycle {

    /** 웹 서버(부트 기본 단계보다 2048 앞)보다 먼저 시작하고 나중에 멈춘다. */
    static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 4096;

    /** 배포가 커밋 번호를 넣어 주는 환경변수 — 시스템 상태의 {@code server.version} 과 같다. */
    private static final String VERSION_ENV = "APP_VERSION";

    private static final AtomicInteger ATTACHED = new AtomicInteger();

    private final ErrorLogFlusher flusher;
    private final Environment environment;
    private volatile boolean running;

    public ErrorCaptureLifecycle(ErrorLogFlusher flusher, Environment environment) {
        this.flusher = flusher;
        this.environment = environment;
    }

    @Override
    public void start() {
        String version = environment.getProperty(VERSION_ENV);
        ErrorCollector.global().version(
                version == null || version.isBlank() ? null : version.strip());
        attach();
        ATTACHED.incrementAndGet();
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        flusher.flush();
        if (ATTACHED.decrementAndGet() <= 0) {
            detach();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    private static void attach() {
        Logger root = rootLogger();
        if (root == null) {
            return;
        }
        synchronized (ErrorCaptureLifecycle.class) {
            if (root.getAppender(ErrorCaptureAppender.NAME) == null) {
                ErrorCaptureAppender appender = new ErrorCaptureAppender(ErrorCollector.global());
                appender.setContext(root.getLoggerContext());
                appender.start();
                root.addAppender(appender);
            }
        }
    }

    private static void detach() {
        Logger root = rootLogger();
        if (root != null) {
            root.detachAppender(ErrorCaptureAppender.NAME);
        }
    }

    private static Logger rootLogger() {
        ILoggerFactory factory = LoggerFactory.getILoggerFactory();
        return factory instanceof LoggerContext context
                ? context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) : null;
    }
}
