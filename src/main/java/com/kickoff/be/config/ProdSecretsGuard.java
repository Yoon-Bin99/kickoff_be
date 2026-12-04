package com.kickoff.be.config;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 운영에서 비밀값이 개발 기본값이면 기동을 멈춘다 (배포 준비, 2026-12-02).
 *
 * <b>왜 기동을 멈추는가.</b> 이 두 값에는 저장소에 적힌 개발 기본값이 있다. 환경변수를
 * 빠뜨리면 서버는 <b>에러도 경고도 없이 그 값으로 뜬다</b> — 그리고 저장소는 공개다.
 * {@code jwt.secret} 이 그 상태면 누구나 아무 userId 의 토큰을 만들어 로그인 없이 그
 * 사람으로 API 를 부를 수 있다. 조용히 뚫린 채로 도는 것보다 뜨지 않는 쪽이 낫다.
 *
 * {@code ACCOUNT_ENC_KEY} 와 같은 방식이다(그쪽은 {@code FieldCipher} 가 멈춘다).
 *
 * <b>값은 어디에도 찍지 않는다.</b> 메시지는 "무엇을 설정하라"까지다 — 기동 실패 로그는
 * 사람이 많이 보는 자리라, 거기 비밀값이 한 번 찍히면 회수할 수 없다. 길이도 적지 않는다.
 *
 * <b>prod 프로파일에서만 돈다.</b> dev 는 그 기본값으로 돌아가는 것이 정상이고, test 는
 * 프로파일 자체가 다르다.
 */
@Component
@Profile("prod")
public class ProdSecretsGuard {

    /** HS256 은 256비트 이상을 요구한다 ({@code JwtTokenProvider} 가 UTF-8 바이트로 쓴다). */
    private static final int JWT_MIN_BYTES = 32;

    /** 저장소에 적힌 개발 기본값. 운영에서 이 값이면 설정을 빠뜨린 것이다. */
    private static final String JWT_DEV_DEFAULT =
            "kickoff-local-dev-secret-key-change-me-in-production-0123456789";

    /** 채팅 서버의 dev 기본값과 같은 문자열 — 양쪽 저장소에 다 적혀 있다. */
    private static final String CHAT_DEV_DEFAULT = "dev-only-chat-internal-secret";

    public ProdSecretsGuard(@Value("${jwt.secret:}") String jwtSecret,
                            @Value("${chat.internal.secret:}") String chatSecret) {
        requireRealSecret("JWT_SECRET", jwtSecret, JWT_DEV_DEFAULT);
        // 이 값 하나로 /internal/** 전체가 열린다. 비어 있으면 채팅이 통째로 멈추고,
        // 개발 기본값이면 그 경로가 공개된 문자열로 열린다.
        requireRealSecret("CHAT_INTERNAL_SECRET", chatSecret, CHAT_DEV_DEFAULT);

        if (jwtSecret.getBytes(StandardCharsets.UTF_8).length < JWT_MIN_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET 이 너무 짧습니다. 32바이트 이상으로 설정하세요.");
        }
    }

    /**
     * <b>"설정하지 않았거나" 를 먼저 말한다</b> (인프라 의견, 2026-12-04).
     *
     * 환경변수를 주지 않으면 {@code application.yaml} 의 개발 기본값이 대신 들어온다 —
     * 그래서 <b>빠뜨린 배포도 "개발 기본값입니다" 쪽으로 걸린다.</b> 그 문구만 보면
     * "값을 잘못 넣었다"로 읽혀, 정작 아무것도 넣지 않은 사람이 자기 상황을 못 알아본다.
     */
    private void requireRealSecret(String name, String value, String devDefault) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 을 설정하세요. 운영에서는 비워 둘 수 없습니다.");
        }
        if (value.equals(devDefault)) {
            throw new IllegalStateException(name + " 을 설정하지 않았거나 저장소에 적힌 개발"
                    + " 기본값입니다. 운영 값으로 설정하세요.");
        }
    }
}
