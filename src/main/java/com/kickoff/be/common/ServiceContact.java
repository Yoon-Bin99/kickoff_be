package com.kickoff.be.common;

/**
 * 문의 연락처 (2026-11-27 확정).
 *
 * <b>한 곳에 둔다.</b> {@link ServiceName} 과 같은 이유다 — 메일 본문·안내 문구 여러
 * 곳에 나가는 값이라, 흩어 두면 바뀔 때 한쪽만 고쳐지고 그 사실이 화면에 드러나지 않는다.
 *
 * <b>이 주소는 받는 주소다.</b> 서버가 메일을 <b>보내는</b> 주소는 환경변수
 * {@code EMAIL_FROM} 이고(받지 않는 주소를 쓴다), 둘은 다르다 — 섞어 쓰면 "발신 전용"
 * 안내가 가리키는 곳이 곧 발신 주소가 되어 안내가 뜻을 잃는다.
 */
public final class ServiceContact {

    /** 문의·신고를 받는 주소. 사람이 읽는 문구에 그대로 싣는다. */
    public static final String SUPPORT_EMAIL = "support@kickoffleague.co.kr";

    private ServiceContact() {
    }
}
