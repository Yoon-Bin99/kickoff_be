package com.kickoff.be.auth.dto;

/**
 * 가입 화면이 따라야 할 서버 정책 (계약서 §3-2, v1.16.1).
 *
 * @param phoneVerificationRequired 서버가 전화번호 인증을 <b>실제로 강제하는지</b>.
 *                                  PHONE_VERIFICATION_REQUIRED 의 현재값이다.
 * @param signupOpen                지금 새 가입을 받는지 (v1.41.0). SIGNUP_ENABLED 의
 *                                  현재값이다. false 면 FE 가 가입 진입을 감추고
 *                                  "곧 열립니다"를 보인다 — 최종 판정은 서버의 403 이다
 */
public record SignupPolicyResponse(boolean phoneVerificationRequired, boolean signupOpen) {
}
