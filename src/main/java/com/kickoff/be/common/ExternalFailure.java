package com.kickoff.be.common;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 외부 호출 실패를 <b>로그·예외 문장에 실어도 되는 모양</b>으로 줄인다.
 *
 * <b>왜 필요한가.</b> 외부 호출 예외의 {@code getMessage()} 에는 우리가 고를 수 없는 것이
 * 섞여 나온다. HTTP 오류는 응답 본문 원문을 싣는데, 제공자에 따라 <b>우리가 보낸 키를 본문에
 * 그대로 되돌려 준다</b>(키 형식 오류 안내 등). I/O 오류는 요청 주소 전체를 싣는데, 키를
 * 쿼리나 경로에 넣는 API 에서는 그 주소가 곧 키다. 로그는 서버 파일로 남고 지우기 어렵다.
 *
 * 그래서 남기는 것을 "어느 호출이, 어떤 상태 코드·오류 코드로 실패했는지"로 제한한다.
 * <ul>
 *   <li>HTTP 오류 → {@code HTTP 401 code=-401} — 상태 코드와, 본문에 짧은 오류 코드 필드가
 *       있으면 그 값만. 본문의 다른 내용(설명 문장 등)은 버린다.</li>
 *   <li>그 밖의 예외 → {@code ResourceAccessException ← SocketTimeoutException} — 예외
 *       종류만. 메시지는 버린다.</li>
 * </ul>
 * 진단 정보가 조금 줄어드는 대신, 어떤 제공자가 어떤 문장을 돌려주든 값이 새지 않는다.
 */
public final class ExternalFailure {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /** 본문에서 오류 코드로 읽을 필드. 앞에 있는 것이 먼저다. */
    private static final List<String> CODE_FIELDS =
            List.of("code", "errorCode", "error_code", "error", "resultCode", "CODE");

    /**
     * 오류 코드로 받아 줄 값의 모양. 짧은 토큰만 받는다 — 문장이나 긴 문자열(키처럼 생긴 값)이
     * 코드 자리에 오더라도 로그로 넘기지 않으려는 것이다.
     */
    private static final Pattern CODE_TOKEN = Pattern.compile("-?[A-Za-z0-9_.]{1,30}");

    /** XML 오류 응답(공공 API)의 코드 칸. */
    private static final Pattern XML_CODE = Pattern.compile(
            "<(?:returnReasonCode|resultCode|errorCode|CODE)>\\s*([^<\\s]{1,30})\\s*</");

    private static final int MAX_CAUSE_DEPTH = 10;

    private ExternalFailure() {
    }

    /** 로그·예외 문장에 넣을 실패 요약. 응답 본문 원문, 요청 주소, 헤더 값은 담지 않는다. */
    public static String describe(Throwable e) {
        if (e == null) {
            return "알 수 없음";
        }
        RestClientResponseException http = find(e, RestClientResponseException.class);
        if (http != null) {
            String code = codeIn(http.getResponseBodyAsString());
            return "HTTP " + http.getStatusCode().value() + (code == null ? "" : " code=" + code);
        }
        Throwable root = root(e);
        String kind = e.getClass().getSimpleName();
        return root == e ? kind : kind + " ← " + root.getClass().getSimpleName();
    }

    /** 응답 본문(JSON 또는 XML)에서 짧은 오류 코드만 꺼낸다. 없으면 {@code null}. */
    public static String codeIn(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String trimmed = body.strip();
        if (trimmed.startsWith("{")) {
            try {
                return codeIn(MAPPER.readValue(trimmed, Map.class));
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        Matcher xml = XML_CODE.matcher(trimmed);
        return xml.find() && CODE_TOKEN.matcher(xml.group(1)).matches() ? xml.group(1) : null;
    }

    /** 이미 읽은 응답 본문에서 짧은 오류 코드만 꺼낸다. 없으면 {@code null}. */
    public static String codeIn(Map<?, ?> body) {
        if (body == null) {
            return null;
        }
        for (String field : CODE_FIELDS) {
            Object value = body.get(field);
            if (value instanceof Map<?, ?> nested) {
                // {"error":{"type":"authentication_error", ...}} 같은 모양
                value = nested.get("type");
            }
            if (value == null) {
                continue;
            }
            String text = String.valueOf(value).strip();
            if (CODE_TOKEN.matcher(text).matches()) {
                return text;
            }
        }
        return null;
    }

    private static <T extends Throwable> T find(Throwable e, Class<T> type) {
        Throwable current = e;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }

    private static Throwable root(Throwable e) {
        Throwable current = e;
        for (int depth = 0; current.getCause() != null && current.getCause() != current
                && depth < MAX_CAUSE_DEPTH; depth++) {
            current = current.getCause();
        }
        return current;
    }
}
