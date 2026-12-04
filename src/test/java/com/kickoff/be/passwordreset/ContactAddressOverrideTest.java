package com.kickoff.be.passwordreset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.common.ServiceContact;
import com.kickoff.be.support.IntegrationTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/**
 * 문의 주소를 설정값으로 바꿀 수 있다 (법무 의견, 2026-12-04).
 *
 * <b>왜 필요한가.</b> 이 주소는 서버가 보내는 메일에 실려 나간다. 상수로만 두면 주소가
 * 바뀌는 날 재빌드와 재배포를 기다려야 하고, 그동안 메일은 이미 받지 않는 주소로 문의를
 * 돌린다. 환경변수와 재기동으로 끝나야 한다.
 *
 * 설정을 주지 않았을 때 기본값이 그대로 나가는 것은 {@code PasswordResetTest} 가 본다 —
 * 이쪽은 <b>설정이 실제로 먹는지</b>만 본다.
 */
@TestPropertySource(properties = "kickoff.contact.email=help@example.com")
class ContactAddressOverrideTest extends IntegrationTestSupport {

    @Test
    @DisplayName("설정한 주소가 메일 본문에 나간다")
    void configuredAddressGoesOut() throws Exception {
        createUser("known@example.com", "김주장", "010-1111-1111");
        emailClient.reset();

        mockMvc.perform(post("/api/auth/password-reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"known@example.com\"}"))
                .andExpect(status().isNoContent());

        assertThat(emailClient.last().body())
                .contains("앱 고객센터 또는 help@example.com로 보내 주세요.")
                .as("설정값이 있으면 코드의 기본 주소는 나가지 않는다")
                .doesNotContain(ServiceContact.SUPPORT_EMAIL);
    }
}
