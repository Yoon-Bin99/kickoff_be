package com.kickoff.be.common;

/**
 * 서비스 이름 (2026-11-27 확정).
 *
 * <b>한 곳에 둔다.</b> 이름은 제목·발신자·문서 첫머리 여러 곳에 나가는데, 흩어 두면
 * 다음에 바뀔 때 한쪽만 고쳐지고 그 사실이 화면에 드러나지 않는다.
 *
 * <b>쓰는 자리가 다르다</b>(법무 표기 원칙):
 * <ul>
 *   <li>{@link #FULL} — 제목, 첫 조항, 발신자처럼 "누구인가"를 또렷이 밝히는 자리.</li>
 *   <li>{@link #SHORT} — 알림·문자·화면 안 문장. 길면 잠금화면에서 잘리고 문장이 무거워진다.</li>
 * </ul>
 *
 * <b>식별자는 이 상수와 무관하다.</b> 패키지({@code com.kickoff.be}), 딥링크
 * ({@code kickoff://}), 쿠키 이름({@code kickoff_rt}), 헤더({@code X-Kickoff-Client}),
 * DB 이름은 바뀌지 않는다 — 바꾸면 이미 깔린 앱의 로그인과 세션이 끊긴다.
 */
public final class ServiceName {

    /** 정식 이름. 쌍점 뒤에 한 칸이다 — 꼴을 바꾸지 않는다. */
    public static final String FULL = "킥오프: 우리들의 리그";

    /** 줄임. 본문에서 서비스를 가리킬 때 쓴다. */
    public static final String SHORT = "킥오프";

    private ServiceName() {
    }
}
