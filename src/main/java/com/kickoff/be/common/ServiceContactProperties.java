package com.kickoff.be.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 문의 연락처 (법무 의견, 2026-12-04).
 *
 * <b>왜 상수에서 설정값으로 옮겼는가.</b> 이 주소는 약관·방침과 서버가 보내는 메일에
 * 함께 나간다. 상수로만 두면 주소가 바뀌는 날 <b>재빌드와 재배포</b>가 필요하고, 그동안
 * 메일은 이미 받지 않는 주소로 문의를 돌린다. 설정값이면 환경변수와 재기동으로 끝난다.
 *
 * <b>기본값은 지금 쓰는 주소다.</b> 설정을 빠뜨린 배포가 빈 주소를 메일에 싣는 것보다,
 * 쓰던 주소가 그대로 나가는 쪽이 낫다 — 바꾸려는 사람은 바꾸러 온 사람이고, 빠뜨리는
 * 사람은 그런 자리가 있는지도 모른다.
 *
 * <b>약관·방침 문서는 이 값을 쓰지 않는다.</b> 그쪽은 사람이 쓴 문장이고 시행일이 붙는
 * 문서라, 서버 설정으로 글자를 갈아 끼우면 "언제부터 어느 주소였는지"가 사라진다.
 * 두 곳이 어긋나지 않게 하는 것은 문서를 개정하는 절차의 몫이다.
 *
 * @param email 환경변수 {@code SUPPORT_CONTACT_EMAIL}. 비우면 {@link ServiceContact#SUPPORT_EMAIL}
 */
@ConfigurationProperties(prefix = "kickoff.contact")
public record ServiceContactProperties(String email) {

    public ServiceContactProperties {
        email = email == null || email.isBlank() ? ServiceContact.SUPPORT_EMAIL : email.strip();
    }
}
