package com.kickoff.be.weather.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import java.net.SocketTimeoutException;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 기상청은 인증키를 <b>주소의 쿼리</b>로 받는다. 그래서 호출이 실패했을 때 예외 메시지를
 * 그대로 남기면 — I/O 오류 문장에는 요청 주소 전체가 실린다 — 키가 로그에 찍힌다.
 */
@ExtendWith(OutputCaptureExtension.class)
class KmaHttpClientLogTest {

    /** 가짜 키. 로그에 이 값이 보이면 실패다. */
    private static final String FAKE_KEY = "FAKEKMAKEY0000TEST0000";

    private static final OffsetDateTime BASE = OffsetDateTime.parse("2026-12-28T05:00:00+09:00");

    @Test
    @DisplayName("연결이 끊겨도 로그에 인증키가 든 주소가 남지 않는다")
    void timeoutDoesNotLogKey(CapturedOutput output) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(anything()).andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThat(client(builder).shortTerm(60, 127, BASE)).isEmpty();

        assertThat(output).contains("기상청 호출이 처음으로 실패했다")
                .contains("SocketTimeoutException")
                .doesNotContain(FAKE_KEY)
                .doesNotContain("serviceKey=");
    }

    @Test
    @DisplayName("인증 오류 본문이 와도 로그에는 상태·오류 코드만 남는다")
    void authErrorDoesNotLogBody(CapturedOutput output) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(anything()).andRespond(withUnauthorizedRequest()
                .body("<OpenAPI_ServiceResponse><cmmMsgHeader>"
                        + "<returnAuthMsg>KEY " + FAKE_KEY + " NOT REGISTERED</returnAuthMsg>"
                        + "<returnReasonCode>30</returnReasonCode></cmmMsgHeader>"
                        + "</OpenAPI_ServiceResponse>")
                .contentType(MediaType.TEXT_XML));

        assertThat(client(builder).shortTerm(60, 127, BASE)).isEmpty();

        assertThat(output).contains("HTTP 401 code=30")
                .doesNotContain(FAKE_KEY);
    }

    private static KmaHttpClient client(RestClient.Builder builder) {
        return new KmaHttpClient(new WeatherProperties(FAKE_KEY, null, null, false), builder);
    }
}
