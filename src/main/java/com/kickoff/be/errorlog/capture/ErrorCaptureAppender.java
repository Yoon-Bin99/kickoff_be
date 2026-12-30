package com.kickoff.be.errorlog.capture;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.UnsynchronizedAppenderBase;

/**
 * ERROR·WARN 로그를 {@link ErrorCollector} 로 보낸다 (계약서 §7-3 「서버 오류 기록」).
 *
 * 스프링 빈이 아니다 — logback 이 들고 있다. 붙이고 떼는 것은
 * {@code ErrorCaptureLifecycle} 이 한다(설정 파일을 따로 두지 않는다 — 지금 로그 파일 형식을
 * 바꾸지 않으려고).
 *
 * <b>여기서는 어떤 일이 있어도 예외를 밖으로 내지 않고, 로그도 남기지 않는다.</b> 로그를 남기는
 * 쪽(요청 처리·스케줄 작업)을 오류 기록 때문에 망가뜨릴 수 없고, 여기서 남긴 로그는 다시 여기로
 * 들어온다.
 */
public class ErrorCaptureAppender extends UnsynchronizedAppenderBase<ILoggingEvent> {

    public static final String NAME = "KICKOFF_ERROR_CAPTURE";

    private final ErrorCollector collector;

    public ErrorCaptureAppender(ErrorCollector collector) {
        this.collector = collector;
        setName(NAME);
    }

    @Override
    protected void append(ILoggingEvent event) {
        // INFO 이하는 가장 먼저 걸러 낸다 — 모든 로그가 이 자리를 지난다.
        if (!event.getLevel().isGreaterOrEqual(Level.WARN) || ErrorCollector.suppressed()) {
            return;
        }
        try {
            CapturedError captured = ErrorEvents.capture(event, RequestRoute.current(),
                    collector.version());
            if (captured != null) {
                collector.record(captured);
            }
        } catch (RuntimeException ignored) {
            // 기록하다 난 오류는 버린다 — 다시 로그로 남기면 되먹는다.
        }
    }
}
