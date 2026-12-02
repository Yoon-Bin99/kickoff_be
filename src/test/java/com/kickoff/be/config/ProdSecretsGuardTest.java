package com.kickoff.be.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * 운영에서 비밀값을 빠뜨리면 기동이 멈춘다 (배포 준비, 2026-12-02).
 *
 * <b>이 테스트가 막는 사고.</b> {@code jwt.secret} 과 {@code chat.internal.secret} 에는
 * 저장소에 적힌 개발 기본값이 있다. 환경변수를 빠뜨린 배포는 <b>에러 없이</b> 그 값으로
 * 뜨는데, 저장소가 공개라 그 상태는 곧 "누구나 아무 계정의 토큰을 만들 수 있다"다.
 *
 * 컨텍스트를 실제로 올려 본다 — 가드 메서드를 직접 부르는 것으로는 {@code @Profile} 이
 * 제대로 걸려 있는지, 빈이 정말 만들어지는지를 알 수 없다. 그 둘이 이 가드의 전부다.
 *
 * DB 는 띄우지 않는다. 가드 클래스 하나만 올리는 작은 컨텍스트라, prod 프로파일이어도
 * 운영 DB 설정을 요구하지 않는다.
 */
class ProdSecretsGuardTest {

    private static final String JWT_DEV_DEFAULT =
            "kickoff-local-dev-secret-key-change-me-in-production-0123456789";
    private static final String CHAT_DEV_DEFAULT = "dev-only-chat-internal-secret";
    private static final String GOOD_JWT = "0123456789abcdef0123456789abcdef-prod";
    private static final String GOOD_CHAT = "prod-chat-internal-secret-value";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ProdSecretsGuard.class);

    @Test
    @DisplayName("운영 값이 제대로 들어가 있으면 뜬다")
    void startsWithRealSecrets() {
        prod(GOOD_JWT, GOOD_CHAT).run(context -> assertThat(context)
                .hasNotFailed()
                .hasSingleBean(ProdSecretsGuard.class));
    }

    @Test
    @DisplayName("JWT_SECRET 이 저장소의 개발 기본값이면 기동이 멈춘다")
    void failsOnDevJwtSecret() {
        prod(JWT_DEV_DEFAULT, GOOD_CHAT).run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("JWT_SECRET"));
    }

    @Test
    @DisplayName("JWT_SECRET 이 비어 있으면 기동이 멈춘다")
    void failsOnEmptyJwtSecret() {
        prod("", GOOD_CHAT).run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("JWT_SECRET"));
    }

    /** HS256 은 256비트 이상을 요구한다 — 짧으면 토큰을 만들다 터진다. */
    @Test
    @DisplayName("JWT_SECRET 이 32바이트 미만이면 기동이 멈춘다")
    void failsOnShortJwtSecret() {
        prod("short-secret", GOOD_CHAT).run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("32바이트"));
    }

    @Test
    @DisplayName("CHAT_INTERNAL_SECRET 이 개발 기본값이면 기동이 멈춘다")
    void failsOnDevChatSecret() {
        prod(GOOD_JWT, CHAT_DEV_DEFAULT).run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("CHAT_INTERNAL_SECRET"));
    }

    @Test
    @DisplayName("CHAT_INTERNAL_SECRET 이 비어 있으면 기동이 멈춘다")
    void failsOnEmptyChatSecret() {
        prod(GOOD_JWT, "").run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageContaining("CHAT_INTERNAL_SECRET"));
    }

    /** 기동 실패 로그는 사람이 많이 보는 자리다 — 거기 비밀값이 찍히면 회수할 수 없다. */
    @Test
    @DisplayName("기동 실패 메시지에 비밀값이 찍히지 않는다")
    void failureNeverPrintsTheValue() {
        prod(JWT_DEV_DEFAULT, CHAT_DEV_DEFAULT).run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .rootCause()
                .hasMessageNotContaining(JWT_DEV_DEFAULT)
                .hasMessageNotContaining(CHAT_DEV_DEFAULT));
    }

    /**
     * dev 에서는 그 기본값으로 도는 것이 정상이다 (로컬의 가짜 데이터만 열린다).
     *
     * 가드가 프로파일을 보지 않으면 로컬 개발이 통째로 막힌다 — 그래서 함께 밟는다.
     */
    @Test
    @DisplayName("dev 프로파일에서는 개발 기본값이어도 뜬다")
    void devProfileIsUntouched() {
        runner.withPropertyValues("spring.profiles.active=dev",
                        "jwt.secret=" + JWT_DEV_DEFAULT,
                        "chat.internal.secret=" + CHAT_DEV_DEFAULT)
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean(ProdSecretsGuard.class));
    }

    private ApplicationContextRunner prod(String jwtSecret, String chatSecret) {
        return runner.withPropertyValues("spring.profiles.active=prod",
                "jwt.secret=" + jwtSecret,
                "chat.internal.secret=" + chatSecret);
    }
}
