package com.kickoff.be.errorlog.capture;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * 로그 한 건을 {@link CapturedError} 로 바꾼다 — 무엇을 남기고 무엇을 버리는지가 전부 여기 있다
 * (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * <b>남기지 않는 것.</b> 예외는 <b>클래스 이름만</b> 본다 — 메시지·{@code toString()} 은 읽지도
 * 않는다(값이 들어 있을 수 있다). 로그는 값이 끼워지기 전의 <b>틀</b>만, 그것도 우리 코드의 로그일
 * 때만 본다. 라이브러리는 틀 자체에 값을 넣어 남기는 일이 있기 때문이다(DB 오류 문장을 그대로
 * 틀로 넘기는 식). 로그 인자는 어떤 경우에도 보지 않는다.
 *
 * <b>묶는 열쇠도 남기는 칸으로만 만든다.</b> 버린 값의 해시를 열쇠에 넣으면, 같은 값이 다시 나왔을
 * 때 같은 열쇠가 되어 그 값을 맞혀 볼 수 있게 된다.
 */
public final class ErrorEvents {

    public static final String OUR_PACKAGE = "com.kickoff.be.";

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final int MAX_FRAMES = 5;
    static final int MAX_CAUSES = 5;
    static final int MAX_TEMPLATE = 200;

    /** 원인 사슬을 따라갈 최대 깊이 — 자기 자신을 원인으로 가리키는 예외에 대비한다. */
    private static final int MAX_CAUSE_DEPTH = 20;

    private ErrorEvents() {
    }

    /**
     * 기록할 로그면 바꿔서 돌려주고, 아니면 null.
     *
     * 기록하는 것: ERROR 전부, 그리고 <b>우리 코드</b>의 WARN. 라이브러리 WARN 은 안내성 잡음이
     * 많아 뺀다 (계약서 §7-3 표).
     */
    public static CapturedError capture(ILoggingEvent event, RequestRoute.Http http,
                                        String version) {
        String loggerName = event.getLoggerName();
        boolean ours = loggerName != null && loggerName.startsWith(OUR_PACKAGE);
        Level level = event.getLevel();
        if (!(Level.ERROR.equals(level) || (Level.WARN.equals(level) && ours))) {
            return null;
        }

        IThrowableProxy thrown = event.getThrowableProxy();
        String exceptionClass = null;
        String innermostCause = null;
        List<String> causes = new ArrayList<>();
        List<StackTraceElement> ourFrames = List.of();
        if (thrown != null) {
            exceptionClass = thrown.getClassName();
            ourFrames = ourFrames(thrown);
            IThrowableProxy cause = thrown.getCause();
            for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
                if (causes.size() < MAX_CAUSES) {
                    causes.add(cause.getClassName());
                }
                innermostCause = cause.getClassName();
                if (ourFrames.isEmpty()) {
                    ourFrames = ourFrames(cause);
                }
                cause = cause.getCause();
            }
        } else {
            // 예외 없이 남긴 로그 — 어디서 남겼는지가 위치다.
            ourFrames = ourFrames(event.getCallerData());
        }

        String template = ours ? truncate(event.getMessage(), MAX_TEMPLATE) : null;
        String levelName = level.toString();
        String location = ourFrames.isEmpty() ? null : display(ourFrames.get(0));
        String id = thrown != null
                ? fingerprint(levelName, exceptionClass, innermostCause,
                        ourFrames.isEmpty() ? null : methodKey(ourFrames.get(0)),
                        http.method(), http.route())
                : fingerprint(levelName, loggerName, template);

        return new CapturedError(
                id,
                levelName,
                exceptionClass,
                List.copyOf(causes),
                location,
                ourFrames.stream().map(ErrorEvents::display).toList(),
                loggerName,
                template,
                http.method(),
                http.route(),
                OffsetDateTime.ofInstant(Instant.ofEpochMilli(event.getTimeStamp()), SEOUL)
                        .truncatedTo(ChronoUnit.MILLIS),
                version);
    }

    private static List<StackTraceElement> ourFrames(IThrowableProxy thrown) {
        StackTraceElementProxy[] proxies = thrown.getStackTraceElementProxyArray();
        if (proxies == null) {
            return List.of();
        }
        StackTraceElement[] elements = new StackTraceElement[proxies.length];
        for (int i = 0; i < proxies.length; i++) {
            elements[i] = proxies[i].getStackTraceElement();
        }
        return ourFrames(elements);
    }

    /**
     * 우리 코드 프레임만, 위에서부터 {@value #MAX_FRAMES}개. 스프링이 만든 프록시·람다 클래스
     * ({@code $$} 가 든 이름)는 뺀다 — 배포마다 이름이 바뀌고 실제 코드 위치도 아니다.
     */
    private static List<StackTraceElement> ourFrames(StackTraceElement[] elements) {
        List<StackTraceElement> frames = new ArrayList<>();
        if (elements == null) {
            return frames;
        }
        for (StackTraceElement element : elements) {
            String className = element.getClassName();
            if (className.startsWith(OUR_PACKAGE) && !className.contains("$$")) {
                frames.add(element);
                if (frames.size() == MAX_FRAMES) {
                    break;
                }
            }
        }
        return frames;
    }

    /** 보여 주는 위치 — {@code 클래스.메서드:줄}. */
    static String display(StackTraceElement element) {
        String at = element.getClassName() + "." + element.getMethodName();
        return element.getLineNumber() > 0 ? at + ":" + element.getLineNumber() : at;
    }

    /**
     * 묶는 데 쓰는 위치 — <b>메서드까지</b>. 줄 번호는 배포마다 밀리므로 보지 않는다. 람다
     * 메서드 이름 끝의 번호({@code lambda$create$3})도 컴파일 순서에 따라 바뀌어 지운다.
     */
    static String methodKey(StackTraceElement element) {
        return element.getClassName() + "." + element.getMethodName().replaceAll("\\$\\d+$", "");
    }

    /** 칸들을 이어 SHA-256 을 내고 앞 16글자를 쓴다. null 은 빈 칸과 구별되게 따로 적는다. */
    static String fingerprint(String... parts) {
        StringBuilder key = new StringBuilder();
        for (String part : parts) {
            key.append(part == null ? "\u0001" : part).append('\u0000');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(key.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String truncate(String text, int maxCodePoints) {
        if (text == null || text.codePointCount(0, text.length()) <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }
}
