package com.kickoff.be.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * ../docs/api-contract.md 의 에러 코드 표와 1:1로 대응한다.
 * 코드/상태를 바꿔야 하면 계약서부터 고칠 것.
 */
@Getter
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    /**
     * 필수 동의를 마치지 않은 계정의 호출 (계약서 §3 「동의」, v1.34.0).
     *
     * <b>401 과 구별되어야 한다.</b> 401 이면 FE 는 refresh 를 타고 실패하면 로그인 화면으로
     * 보내는데, 여기서 필요한 것은 동의 화면이다 — 로그인은 이미 돼 있다.
     */
    CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "필수 항목에 동의해야 서비스를 이용할 수 있습니다."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    /**
     * 로그인 실패 반복 (계약서 §0, v1.25.1).
     *
     * VERIFICATION_RATE_LIMITED 를 재사용하지 않는다. §7-1 이 AI 한도에서 같은 판단을
     * 했다 — 코드가 상황을 가리키지 못하면 FE 가 안내를 고를 수 없다. 여기서는 "잠시 후
     * 다시" 와 함께 비밀번호 재설정을 권해야 하는데, 인증번호 문구로는 그게 안 된다.
     */
    LOGIN_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS,
            "로그인 시도가 너무 많습니다. 잠시 후 다시 시도해주세요."),
    /**
     * access 만료(UNAUTHORIZED)와 반드시 구분해야 한다 (계약서 §3, v1.7.0).
     * FE 는 이 코드일 때만 로그인 화면으로 보낸다 — UNAUTHORIZED 는 refresh 를 한 번
     * 시도해 볼 신호이고, 이건 그 시도마저 실패했다는 뜻이다.
     */
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 사용자입니다."),
    TEAM_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 팀입니다."),
    /** 팀원 명단은 30명까지 (계약서 §4-1, v1.8.0). */
    TEAM_MEMBER_LIMIT(HttpStatus.BAD_REQUEST, "팀원은 30명을 넘을 수 없습니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 팀원입니다."),
    /**
     * 운영자가 지우려는 명단 한 줄이 가입한 계정과 이어져 있다
     * (계약서 §7-2 운영자 API, v1.40.0).
     *
     * 그 사람은 스스로 팀에서 나가거나 탈퇴할 수 있다 — 운영자가 대신 지울 일이 아니다.
     * 운영자 수단은 <b>가입한 적 없는 사람의 이름</b>을 위한 것이다.
     */
    MEMBER_HAS_ACCOUNT(HttpStatus.CONFLICT, "가입한 계정과 이어진 명단은 지울 수 없습니다."),
    RECORD_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 경기 기록입니다."),
    /**
     * 스쿼드 메이커 (계약서 §4-4, v1.28.0).
     *
     * <b>계약서 §0 에 아직 없는 코드다 — supervisor 에게 추가를 보고했다.</b> 기존 코드를
     * 재사용하지 않은 것은 §4-1 의 선례를 따른 것이다(팀원·경기 기록이 각자 코드를 갖는다).
     * 없는 스쿼드와 남의 팀 스쿼드가 같은 404 로 나가는 것도 같은 이유다 — 구분해서
     * 알려 주면 남의 팀에 어떤 스쿼드 id 가 있는지 떠볼 수 있다.
     */
    SQUAD_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 스쿼드입니다."),
    /** 매칭에서 기록 만들기 (계약서 §4-1, v1.10.0). */
    RECORD_NOT_AVAILABLE(HttpStatus.CONFLICT, "아직 전적을 기록할 수 없는 경기입니다."),
    RECORD_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 이 경기의 전적을 기록했습니다."),
    /** 팀 관리자 (계약서 §4-2, v1.9.0). */
    ALREADY_TEAM_ADMIN(HttpStatus.CONFLICT, "이미 이 팀의 관리자입니다."),
    TEAM_ADMIN_LIMIT(HttpStatus.BAD_REQUEST, "관리자는 5명을 넘을 수 없습니다."),
    ADMIN_NOT_FOUND(HttpStatus.NOT_FOUND, "이 팀의 관리자가 아닙니다."),
    /** 팀 소속·가입 (계약서 §4-3, v1.11.0). */
    JOIN_ALREADY_REQUESTED(HttpStatus.CONFLICT, "이미 가입 신청이 대기 중입니다."),
    ALREADY_TEAM_MEMBER(HttpStatus.CONFLICT, "이미 이 팀 소속입니다."),
    JOIN_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 가입 신청입니다."),
    JOIN_NOT_PENDING(HttpStatus.CONFLICT, "이미 처리된 가입 신청입니다."),
    TEAM_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 팀을 보유하고 있습니다."),
    TEAM_REQUIRED(HttpStatus.BAD_REQUEST, "팀을 먼저 등록해야 합니다."),
    POST_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 모집글입니다."),
    POST_NOT_OPEN(HttpStatus.CONFLICT, "모집 중인 글이 아닙니다."),

    /**
     * 운영 조치로 가려졌거나 삭제된 콘텐츠 (계약서 §7-2, v1.35.0).
     *
     * <b>404 가 아니라 410 이다.</b> 404 로 답하면 "없는 글"과 구별되지 않는데, 여기서는
     * 조치가 있었다는 사실을 그 자리에 남겨야 한다(정보통신망법 제44조의2 제2항).
     * 던지는 쪽이 message 를 상태에 맞는 표시 문구로 덮어쓴다 (ModerationResponse#messageFor).
     */
    CONTENT_MODERATED(HttpStatus.GONE, "운영 정책에 따라 조치된 게시물입니다"),
    /**
     * 신청이 달린 글을 지우려 했다 (계약서 §5, v1.31.3 / 문구 v1.31.4).
     *
     * 메시지에 <b>대안을 함께 적는다.</b> 작성자가 글을 지우려는 뜻은 보통 "더 받고 싶지
     * 않다"인데, 그 길이 마감(status=CLOSED)이라는 것을 모르면 안내가 막다른 길이 된다.
     * 계약서가 FE·서버 문구까지 못박은 것도 같은 이유다.
     *
     * <b>"이력"과 "거절·취소 포함"이 문구에 들어간 이유</b>(v1.31.4): 화면의 "신청 N건"
     * ({@code requestCount})은 대기·수락만 세는데 삭제를 막는 기준은 모든 상태다. 그래서
     * <b>"신청 0건"으로 보이는 글이 지워지지 않는</b> 경우가 생긴다 — 거절·취소된 신청만
     * 남은 글이다. 문구가 "신청이 있는 글"이면 사용자는 화면과 안내가 어긋난다고 읽는다.
     */
    POST_HAS_REQUESTS(HttpStatus.CONFLICT,
            "신청 이력이 있는 글은 삭제할 수 없어요(거절·취소된 신청 포함). "
                    + "더 받지 않으려면 마감으로 바꿔 주세요."),
    SELF_REQUEST_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "자기 팀의 글에는 신청할 수 없습니다."),
    DUPLICATE_REQUEST(HttpStatus.CONFLICT, "이미 신청한 글입니다."),
    REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 신청입니다."),
    REQUEST_NOT_PENDING(HttpStatus.CONFLICT, "이미 처리된 신청입니다."),
    REQUEST_NOT_ACCEPTED(HttpStatus.CONFLICT, "수락된 신청이 아닙니다."),
    /*
     * 회원 탈퇴 (계약서 §3-4, v1.23.0).
     *
     * PASSWORD_MISMATCH 가 400 인 것은 <b>일부러다.</b> 401 을 쓰면 FE 인터셉터가 세션
     * 만료로 오인해 refresh 를 타고, 사용자는 비밀번호를 틀린 줄도 모른 채 화면이 튄다.
     */
    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "비밀번호가 일치하지 않습니다."),
    ACTIVE_MATCH_EXISTS(HttpStatus.CONFLICT, "예정된 매칭이 있어 탈퇴할 수 없습니다."),
    MATCH_CANCEL_EXPIRED(HttpStatus.CONFLICT, "이미 지난 경기는 매칭을 취소할 수 없습니다."),
    // CHAT_CLOSED 가 여기 있었다. 매칭 채팅이 별도 서버로 가면서 BE 에는 이 코드를 낼
    // 경로가 하나도 남지 않았다 (v1.31.0, 계약서 §10 전환 순서 4). 계약서 §0 의 에러
    // 목록에는 그대로 있고, 이제 채팅 서버가 낸다.
    REVIEW_NOT_AVAILABLE(HttpStatus.CONFLICT, "아직 리뷰를 쓸 수 없는 매칭입니다."),
    REVIEW_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 리뷰를 작성했습니다."),
    /*
     * 고객센터 AI 호출 한도 (계약서 §7-1, v1.22.0). 전화번호 인증의
     * VERIFICATION_RATE_LIMITED 를 재사용하지 않는다 — 화면도 안내도 다른 자리라,
     * 한 코드로 묶으면 FE 가 "인증번호를 너무 많이 요청했다"는 문구를 고객센터에 띄운다.
     */
    SUPPORT_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS,
            "문의가 너무 빠릅니다. 잠시 후 다시 보내 주세요."),
    UNSUPPORTED_PROVIDER(HttpStatus.BAD_REQUEST, "지원하지 않는 소셜 로그인입니다."),
    OAUTH_FAILED(HttpStatus.UNAUTHORIZED, "소셜 로그인에 실패했습니다."),
    /**
     * 웹 OAuth 일회용 코드가 없거나 만료(60초)·재사용됨 (계약서 §3-1, v1.26.0).
     *
     * 셋을 구분해 주지 않는다 — 어느 쪽이든 사용자가 할 일은 다시 로그인 하나뿐이고,
     * 구분해 주면 코드 추측에 힌트가 된다. OAUTH_FAILED 와 나눈 이유는 FE 안내가 달라서다:
     * 이쪽은 "로그인에 실패했다"가 아니라 "시간이 지나 다시 눌러야 한다"에 가깝다.
     */
    OAUTH_CODE_INVALID(HttpStatus.UNAUTHORIZED, "로그인 정보가 만료되었습니다. 다시 시도해 주세요."),
    /** v1.3.4 에서 자동 연동이 폐지돼 지금은 쓰지 않는다. 연동 기능이 생기는 v2 를 위해 남긴다. */
    EMAIL_CONSENT_REQUIRED(HttpStatus.BAD_REQUEST, "이메일 제공에 동의해야 가입할 수 있습니다."),
    PHONE_REQUIRED(HttpStatus.BAD_REQUEST, "전화번호를 먼저 등록해야 합니다."),
    PLACE_SEARCH_FAILED(HttpStatus.BAD_GATEWAY, "장소 검색에 실패했습니다."),

    /** 가입 폼 강화 (계약서 §3, v1.16.0). 이메일 중복은 예전부터 EMAIL_ALREADY_EXISTS 다. */
    NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다."),
    PHONE_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 전화번호입니다."),

    /**
     * 가입을 닫아 둔 동안의 가입 시도 (계약서 §3 {@code signup-policy}, v1.41.0).
     *
     * 403 이다 — 요청이 잘못된 것이 아니라 지금 그 길이 닫혀 있다. 이미 있는 계정의
     * 로그인·이용은 그대로이므로 401 도 아니다.
     */
    SIGNUP_CLOSED(HttpStatus.FORBIDDEN, "지금은 새 가입을 받지 않습니다. 곧 열립니다."),

    /** 전화번호 문자 인증 (계약서 §3-2, v1.15.0). */
    PHONE_NOT_VERIFIED(HttpStatus.BAD_REQUEST, "전화번호 인증이 필요합니다."),
    VERIFICATION_CODE_MISMATCH(HttpStatus.BAD_REQUEST, "인증번호가 일치하지 않습니다."),
    VERIFICATION_EXPIRED(HttpStatus.BAD_REQUEST, "인증번호가 만료되었습니다. 다시 받아 주세요."),
    VERIFICATION_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "인증번호를 너무 자주 요청했습니다. 잠시 후 다시 시도해주세요."),
    SMS_SEND_FAILED(HttpStatus.BAD_GATEWAY, "인증번호 발송에 실패했습니다."),

    /**
     * 이용 제한 중인 계정의 호출 (계약서 §7-2 「이용 제한」, v1.35.0).
     *
     * 동의 거부와 같은 403 이라 FE 는 코드로 가른다 — 이쪽은 이용 제한 안내 화면이다.
     */
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "이용이 제한된 계정입니다."),

    // ── 운영자 인증 (계약서 §7-2 「운영자 인증」, v1.35.1)

    /**
     * 운영자 API 를 운영자 세션 없이(또는 만료된 세션으로) 불렀다.
     *
     * <b>403 이 아니라 401 이다.</b> FE 는 이 코드를 보고 OTP 입력 화면을 띄운다 —
     * 403 이면 "권한이 없다"로 읽혀 운영자 메뉴 자체가 사라진다.
     */
    OPERATOR_SESSION_REQUIRED(HttpStatus.UNAUTHORIZED, "운영자 인증이 필요합니다."),
    OPERATOR_OTP_INVALID(HttpStatus.UNAUTHORIZED, "일회용 비밀번호가 올바르지 않습니다."),
    OPERATOR_OTP_LOCKED(HttpStatus.TOO_MANY_REQUESTS,
            "여러 번 틀렸습니다. 15분 뒤에 다시 시도해 주세요."),

    // ── 차단 (계약서 §7-2, v1.35.0)

    /**
     * 차단하려는 팀과 예정된 매칭이 있다. {@code cancelUpcomingMatch: true} 로 다시
     * 보내야 한다 — 조율 수단만 끊고 경기를 남기면 양 팀이 구장에서 만난다.
     */
    BLOCK_HAS_UPCOMING_MATCH(HttpStatus.CONFLICT,
            "예정된 매칭이 있습니다. 취소와 함께 차단할 수 있습니다."),

    /**
     * 차단 관계라 신청할 수 없다.
     *
     * <b>문구가 차단 사실을 드러내지 않는다</b> (계약서 §7-2) — 상대에게 차단을 알리지
     * 않는 것이 이 기능의 전제다. "차단당했습니다"라고 답하면 그 전제가 무너진다.
     */
    REQUEST_NOT_ALLOWED(HttpStatus.CONFLICT, "지금은 이 팀에 신청할 수 없습니다."),

    // ── 신고 (계약서 §7-2, v1.35.0)

    REPORT_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 신고한 내용입니다."),
    REPORT_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS,
            "신고를 너무 많이 하셨습니다. 내일 다시 시도해 주세요."),
    REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 신고입니다."),

    /**
     * 운영자 계정은 이용 제한 대상이 될 수 없다 (계약서 §7-2, v1.37.3).
     *
     * <b>400 이 아니라 409 다.</b> 요청 값이 틀린 것이 아니라 대상의 상태 때문에 할 수
     * 없는 일이고, FE 가 "기간이 범위를 벗어났다"(400)와 구별해야 안내가 갈린다.
     */
    OPERATOR_NOT_SUSPENDABLE(HttpStatus.CONFLICT, "운영자 계정은 이용을 제한할 수 없습니다."),

    /**
     * 보관 기간이 지나 삭제된 채팅방 (계약서 §6-1·§10).
     *
     * 채팅 서버가 내리던 코드인데, 채팅 메시지 신고가 그 서버에 물어보면서 BE 로도
     * 나오게 됐다 — 같은 상황에 같은 코드를 쓴다.
     */
    CHAT_EXPIRED(HttpStatus.GONE, "보관 기간이 지나 삭제된 대화입니다."),

    /** 채팅 서버가 답하지 않음 (계약서 §10). 채팅 메시지 신고에서만 나온다. */
    CHAT_UPSTREAM_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE,
            "잠시 후 다시 시도해 주세요."),

    /** 아래 둘은 계약서 표에는 없지만, 모든 4xx/5xx 가 같은 형식으로 나가야 해서 둔다. */
    /**
     * 경로는 있는데 메서드가 틀린 경우 (계약서 §0, v1.12.1).
     *
     * NOT_FOUND 와 같은 취지다 — 클라이언트 실수를 서버 장애로 오인하지 않게 한다.
     * 실제로 FE 가 accept 를 PATCH 로 부르고 500 을 받아 서버 회귀로 판단한 일이 있었다.
     */
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 경로를 찾을 수 없습니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }
}
