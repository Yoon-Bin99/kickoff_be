package com.kickoff.be.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.user.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/**
 * 시스템 상태는 키의 <b>설정 여부</b>만 싣는다 — 값은 전체·일부·길이·해시 어떤 형태로도 안 된다
 * (계약서 §7-3). 가짜 키를 넣고 응답 본문 어디에도 그 문자열이 없음을 본다.
 *
 * 소셜 로그인·문자 키는 넣지 않는다. 넣으면 실제 어댑터가 테스트용 대역과 함께 떠서 기동이
 * 달라진다 — 그 둘은 같은 {@code present} 판정을 쓰므로 여기서 본 것으로 충분하다.
 */
@TestPropertySource(properties = {
        "place.kakao.rest-key=" + AdminSystemKeysTest.PLACE_KEY,
        "holiday.kakao.admin-key=" + AdminSystemKeysTest.HOLIDAY_KEY,
        "kickoff.ai-support.api-key=" + AdminSystemKeysTest.AI_KEY,
        "chat.internal.secret=" + AdminSystemKeysTest.CHAT_SECRET,
        "APP_VERSION=abc1234"
})
class AdminSystemKeysTest extends IntegrationTestSupport {

    static final String PLACE_KEY = "FAKEPLACEKEY0000TEST0001";
    static final String HOLIDAY_KEY = "FAKEHOLIDAYKEY00TEST0002";
    static final String AI_KEY = "FAKEAIKEY0000000TEST0003";
    static final String CHAT_SECRET = "FAKECHATSECRET00TEST0004";

    @Test
    @DisplayName("키를 넣으면 configured 만 true 가 되고 값은 응답 어디에도 없다")
    void keyValuesNeverLeave() throws Exception {
        User operator = createUser("operator@kickoff.test", "운영자", "010-9999-9999");

        String body = bodyOf(mockMvc.perform(get("/api/admin/system")
                        .header(HttpHeaders.AUTHORIZATION, bearer(operator))
                        .header(OperatorGuard.HEADER, operatorToken(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.integrations[2].key").value("KAKAO_PLACE"))
                .andExpect(jsonPath("$.integrations[2].configured").value(true))
                .andExpect(jsonPath("$.integrations[3].configured").value(true))
                .andExpect(jsonPath("$.integrations[7].configured").value(true))
                .andExpect(jsonPath("$.integrations[9].configured").value(true))
                // 배포가 넣어 주는 커밋 번호는 그대로 나간다
                .andExpect(jsonPath("$.server.version").value("abc1234")));

        for (String secret : new String[] {PLACE_KEY, HOLIDAY_KEY, AI_KEY, CHAT_SECRET,
                operatorTotpProperties.secret()}) {
            assertThat(body).doesNotContain(secret)
                    // 일부만 실려도 안 된다 — 앞뒤 여섯 글자로도 본다
                    .doesNotContain(secret.substring(0, 6))
                    .doesNotContain(secret.substring(secret.length() - 6));
        }
    }
}
