package com.kickoff.be.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * 외부 호출 실패 요약. 지키려는 것은 하나다 — <b>응답 본문 원문과 요청 주소가 요약에 실리지
 * 않는다.</b> 그 둘에 키가 들어 있는 제공자가 실제로 있다.
 */
class ExternalFailureTest {

    /** 가짜 키. 요약에 이 값이 보이면 실패다. */
    private static final String FAKE_KEY = "FAKEKEY0000TEST0000VALUE";

    @Test
    @DisplayName("HTTP 오류는 상태 코드와 오류 코드만 남는다 — 본문에 되돌아온 키는 버린다")
    void httpErrorKeepsOnlyStatusAndCode() {
        HttpClientErrorException e = http(HttpStatus.UNAUTHORIZED,
                "{\"msg\":\"wrong appKey(" + FAKE_KEY + ") format\",\"code\":-401}");

        assertThat(ExternalFailure.describe(e)).isEqualTo("HTTP 401 code=-401");
    }

    @Test
    @DisplayName("I/O 오류는 예외 종류만 남는다 — 메시지에 실린 주소(쿼리의 키)는 버린다")
    void ioErrorKeepsOnlyExceptionKinds() {
        ResourceAccessException e = new ResourceAccessException(
                "I/O error on GET request for \"https://api.example.test/x?serviceKey="
                        + FAKE_KEY + "&pageNo=1\": Read timed out",
                new SocketTimeoutException("Read timed out"));

        assertThat(ExternalFailure.describe(e))
                .isEqualTo("ResourceAccessException ← SocketTimeoutException")
                .doesNotContain(FAKE_KEY);
    }

    @Test
    @DisplayName("다른 예외에 싸여 있어도 HTTP 오류를 찾아 같은 모양으로 줄인다")
    void wrappedHttpError() {
        RuntimeException e = new IllegalStateException("wrapper " + FAKE_KEY,
                http(HttpStatus.BAD_REQUEST, "{\"errorCode\":\"InvalidFrom\","
                        + "\"errorMessage\":\"" + FAKE_KEY + " 010-1234-5678\"}"));

        assertThat(ExternalFailure.describe(e)).isEqualTo("HTTP 400 code=InvalidFrom");
    }

    @Test
    @DisplayName("오류 코드 칸에 긴 값이나 문장이 와도 넘기지 않는다")
    void codeMustBeShortToken() {
        assertThat(ExternalFailure.codeIn("{\"code\":\"" + FAKE_KEY + FAKE_KEY + "\"}")).isNull();
        assertThat(ExternalFailure.codeIn("{\"error\":\"key " + FAKE_KEY + " is wrong\"}")).isNull();
        assertThat(ExternalFailure.codeIn("not json " + FAKE_KEY)).isNull();
        assertThat(ExternalFailure.codeIn((String) null)).isNull();
    }

    @Test
    @DisplayName("제공자마다 다른 오류 코드 칸을 읽는다")
    void codeFields() {
        // OAuth 토큰 교환
        assertThat(ExternalFailure.codeIn(Map.of("error", "invalid_grant",
                "error_description", "authorization code " + FAKE_KEY + " not found")))
                .isEqualTo("invalid_grant");
        // 중첩된 오류 객체
        assertThat(ExternalFailure.codeIn("{\"type\":\"error\",\"error\":"
                + "{\"type\":\"authentication_error\",\"message\":\"" + FAKE_KEY + "\"}}"))
                .isEqualTo("authentication_error");
        // 공공 API 의 XML 오류
        assertThat(ExternalFailure.codeIn("<OpenAPI_ServiceResponse><cmmMsgHeader>"
                + "<returnAuthMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</returnAuthMsg>"
                + "<returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>"))
                .isEqualTo("30");
    }

    private static HttpClientErrorException http(HttpStatus status, String body) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(),
                body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }
}
