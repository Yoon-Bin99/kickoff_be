package com.kickoff.be.errorlog.capture;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 로그 한 건에서 뽑아낸, 값이 섞일 수 없는 것들 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * <b>여기 없는 것이 이 기능의 요점이다.</b> 값이 끼워진 문장, 로그 인자, 예외 메시지, 요청의
 * 실제 주소·본문·쿼리, 이용자 번호, IP 는 처음부터 담지 않는다. 담지 않았으니 저장될 수도,
 * 묶는 열쇠({@link #id})에 섞일 수도 없다.
 *
 * @param id              종류의 지문 — 아래 칸들로만 만든다 ({@link ErrorEvents})
 * @param level           {@code ERROR} 또는 {@code WARN}
 * @param exceptionClass  예외 클래스 이름. 예외 없이 남긴 로그면 null
 * @param causeClasses    원인 사슬의 클래스 이름들(바깥에서 안쪽, 최대 5개)
 * @param location        처음 만나는 우리 코드 {@code 클래스.메서드:줄}. 없으면 null
 * @param frames          우리 코드 프레임 최대 5개
 * @param logger          로거 이름
 * @param messageTemplate 값이 끼워지기 전의 문장 틀. 우리 코드의 로그일 때만
 * @param httpMethod      요청 처리 중이면 메서드
 * @param route           요청 처리 중이고 경로가 정해졌으면 그 <b>패턴</b>
 * @param occurredAt      난 시각(서울)
 * @param version         그때의 서버 버전
 */
public record CapturedError(
        String id,
        String level,
        String exceptionClass,
        List<String> causeClasses,
        String location,
        List<String> frames,
        String logger,
        String messageTemplate,
        String httpMethod,
        String route,
        OffsetDateTime occurredAt,
        String version
) {

    public LocalDate day() {
        return occurredAt.toLocalDate();
    }
}
