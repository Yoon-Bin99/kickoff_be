package com.kickoff.be.auth.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 가입 스위치 (계약서 §3 — {@code signup-policy}, v1.41.0).
 *
 * <b>왜 스위치가 필요한가.</b> 문자 인증을 켤 수 없는 동안에는 가입을 닫고 둘러보기만
 * 공개할 수 있어야 한다. 서비스를 내리거나 코드를 고치는 대신, 환경변수와 재기동으로
 * 바꾼다 — 다시 여는 날 재배포를 기다리지 않아도 된다.
 *
 * <b>닫는 것은 "새 계정이 만들어지는 길"뿐이다.</b> 이미 있는 계정의 로그인·토큰 갱신·
 * 비밀번호 재설정·그 밖의 모든 API 는 영향이 없다. 닫아 두고도 서비스는 정상으로 돈다.
 *
 * @param enabled 환경변수 {@code SIGNUP_ENABLED}. <b>기본 true</b> — 설정을 빠뜨린 배포가
 *                가입을 막는 쪽으로 실패하면, 아무도 들어올 수 없는 서비스가 조용히
 *                정상처럼 보인다. 닫는 것은 의도가 있을 때만이어야 한다
 */
@ConfigurationProperties(prefix = "kickoff.signup")
public record SignupProperties(Boolean enabled) {

    public SignupProperties {
        enabled = enabled == null || enabled;
    }

    public boolean isOpen() {
        return Boolean.TRUE.equals(enabled);
    }
}
