package com.kickoff.be.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.support.StubOAuthClient;
import com.kickoff.be.user.entity.User;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 가입을 닫아 둔 동안 (계약서 §3 {@code signup-policy}, v1.41.0).
 *
 * <b>왜 스위치가 필요한가.</b> 문자 인증을 켤 수 없는 동안에는 가입을 닫고 둘러보기만
 * 공개할 수 있어야 한다. 서비스를 내리거나 코드를 고치는 대신 환경변수로 바꾼다.
 *
 * <b>닫는 것은 "새 계정이 만들어지는 길"뿐이다.</b> 그래서 이 테스트의 절반은 <b>막히지
 * 않는 것</b>을 본다 — 이미 있는 계정의 로그인, 연동된 소셜 계정의 로그인, 로그인한
 * 사람의 번호 변경용 인증번호. 거기까지 막히면 가입을 닫는 순간 기존 사용자 전원이
 * 함께 막힌다.
 */
@TestPropertySource(properties = "kickoff.signup.enabled=false")
class SignupClosedTest extends IntegrationTestSupport {

    private static final String REDIRECT = "exp://192.168.0.10:8081/--/auth";

    // ── 막히는 것

    @Test
    @DisplayName("이메일 가입은 403 SIGNUP_CLOSED 다")
    void emailSignupIsClosed() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"new@example.com","password":"pass1234!",
                                 "nickname":"새사람","phone":"010-5555-5555",
                                 "consents":{"age14":true,"terms":true,"privacy":true}}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SIGNUP_CLOSED"))
                .andExpect(jsonPath("$.message")
                        .value("지금은 새 가입을 받지 않습니다. 곧 열립니다."));

        assertThat(userRepository.count()).isZero();
    }

    /**
     * <b>중복 검사보다 먼저 막는다</b> (계약서 §3).
     *
     * 뒤에 두면 403 을 받기 전에 409 가 나가, 닫아 둔 동안에도 "그 주소는 이미 쓰이고
     * 있다"가 새어 나간다 — 아무나 부를 수 있는 경로에서 가입자 명단을 확인할 수 있게 된다.
     */
    @Test
    @DisplayName("이미 있는 이메일로 시도해도 409 가 아니라 403 이다")
    void closedBeatsDuplicateCheck() throws Exception {
        createUser("taken@example.com", "기존사람", "010-1111-1111");

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"taken@example.com","password":"pass1234!",
                                 "nickname":"기존사람","phone":"010-1111-1111",
                                 "consents":{"age14":true,"terms":true,"privacy":true}}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SIGNUP_CLOSED"));
    }

    /**
     * 처음 보는 소셜 계정은 만들지 않는다 (계약서 §3).
     *
     * 전달은 <b>기존 실패 방식 그대로</b>다 — 복귀 URL 의 {@code error} 파라미터. 소셜
     * 로그인은 브라우저 리다이렉트로 끝나는 흐름이라 JSON 으로 403 을 줄 자리가 없다.
     */
    @Test
    @DisplayName("처음 보는 소셜 계정은 만들지 않고 error=SIGNUP_CLOSED 로 돌려보낸다")
    void firstSocialSignupIsClosed() throws Exception {
        kakaoStub.willReturn("kakao-new", "카카오사용자");

        Map<String, String> params = login();

        assertThat(params.get("error")).isEqualTo("SIGNUP_CLOSED");
        assertThat(params.get("token")).isNull();
        assertThat(userRepository.count()).isZero();
        assertThat(socialAccountRepository.count()).isZero();
    }

    /** 로그인하지 않은 요청은 가입용으로 본다 — 그 경로가 가입 화면의 것이다. */
    @Test
    @DisplayName("가입용 인증번호 발송은 403 이다")
    void signupVerificationIsClosed() throws Exception {
        mockMvc.perform(post("/api/auth/phone/verifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"010-5555-5555\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SIGNUP_CLOSED"));
    }

    // ── 막히지 않는 것

    @Test
    @DisplayName("signup-policy 의 signupOpen 이 false 다")
    void policySaysClosed() throws Exception {
        mockMvc.perform(get("/api/auth/signup-policy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signupOpen").value(false))
                // 같이 내려가는 값이 사라지면 FE 의 인증 UI 판정이 바뀐다
                .andExpect(jsonPath("$.phoneVerificationRequired").exists());
    }

    @Test
    @DisplayName("이미 있는 계정의 로그인은 그대로다")
    void existingLoginStillWorks() throws Exception {
        createUserWithPassword("member@example.com", "기존사람", "010-1111-1111", "pass1234!");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"member@example.com","password":"pass1234!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    /**
     * 연동 이력이 있으면 그대로 로그인한다 (계약서 §3-1 규칙 1).
     *
     * 스위치를 규칙 1 <b>뒤</b>에 둔 이유가 이것이다 — 앞에 두면 가입을 닫는 순간 기존
     * 소셜 사용자 전원이 로그인하지 못한다.
     */
    @Test
    @DisplayName("연동된 소셜 계정의 로그인은 그대로다")
    void linkedSocialLoginStillWorks() throws Exception {
        User existing = createUser("social@example.com", "소셜사용자", "010-2222-2222");
        linkKakao(existing, "kakao-linked");

        kakaoStub.willReturn("kakao-linked", "소셜사용자");
        Map<String, String> params = login();

        assertThat(params.get("error")).isNull();
        assertThat(params.get("isNewUser")).isEqualTo("false");
        assertThat(tokenProvider.parseUserId(params.get("token"))).isEqualTo(existing.getId());
    }

    /**
     * 로그인한 사람의 번호 변경용 발송은 그대로다 (계약서 §3).
     *
     * 이미 가입한 사람의 일이라 막을 이유가 없다. 경로가 가입용과 같아서, 토큰이 실려
     * 왔는지로 가른다.
     */
    @Test
    @DisplayName("로그인한 계정의 번호 변경용 발송은 그대로 나간다")
    void phoneChangeVerificationStillWorks() throws Exception {
        User user = createUser("member@example.com", "기존사람", "010-1111-1111");

        mockMvc.perform(post("/api/auth/phone/verifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"010-3333-3333\"}"))
                .andExpect(status().isNoContent());
    }

    /** 닫아 둔 동안의 요청이 한도를 먹으면, 다시 열었을 때 그 사람이 한동안 못 받는다. */
    @Test
    @DisplayName("막힌 발송은 레이트리밋을 먹지 않는다")
    void closedSendDoesNotConsumeTheQuota() throws Exception {
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/auth/phone/verifications")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phone\":\"010-5555-5555\"}"))
                    .andExpect(status().isForbidden());
        }

        User user = createUser("member@example.com", "기존사람", "010-1111-1111");
        mockMvc.perform(post("/api/auth/phone/verifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"010-3333-3333\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("비밀번호 재설정은 그대로다")
    void passwordResetStillWorks() throws Exception {
        createUserWithPassword("member@example.com", "기존사람", "010-1111-1111", "pass1234!");

        mockMvc.perform(post("/api/auth/password-reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member@example.com\"}"))
                .andExpect(status().isNoContent());
    }

    // ── 헬퍼

    private void linkKakao(User user, String providerUserId) {
        transactionTemplate.executeWithoutResult(status -> socialAccountRepository.save(
                com.kickoff.be.oauth.entity.SocialAccount.builder()
                        .user(userRepository.findById(user.getId()).orElseThrow())
                        .provider(com.kickoff.be.oauth.entity.AuthProvider.KAKAO)
                        .providerUserId(providerUserId)
                        .build()));
    }

    private Map<String, String> login() throws Exception {
        String state = authorize("kakao", kakaoStub);
        ResultActions callback = mockMvc.perform(
                        get("/api/auth/oauth/{p}/callback", "kakao")
                                .param("code", "code-" + state.hashCode())
                                .param("state", state))
                .andExpect(status().isFound());
        String location = callback.andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).isNotNull();
        return UriComponentsBuilder.fromUriString(location).build()
                .getQueryParams().toSingleValueMap();
    }

    private String authorize(String provider, StubOAuthClient stub) throws Exception {
        mockMvc.perform(get("/api/auth/oauth/{p}/authorize", provider)
                        .param("redirect", REDIRECT))
                .andExpect(status().isFound());
        return stub.lastState();
    }
}
