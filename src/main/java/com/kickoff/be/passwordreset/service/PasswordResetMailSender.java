package com.kickoff.be.passwordreset.service;

import com.kickoff.be.common.ExternalFailure;
import com.kickoff.be.common.LogMask;
import com.kickoff.be.common.ServiceContactProperties;
import com.kickoff.be.email.client.EmailClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 재설정 코드 메일 발송 (계약서 §3-3, v1.23.0).
 *
 * AFTER_COMMIT 이라 롤백된 요청의 유령 메일이 나가지 않고, @Async 라 SMTP 왕복이 응답을
 * 붙잡지 않는다. <b>어떤 예외도 밖으로 내지 않는다</b> — 계약이 "발송 실패도 204"를
 * 요구하고, 실패가 응답에 비치면 그게 곧 존재 신호다.
 *
 * 여기서는 DB 를 쓰지 않는다. AFTER_COMMIT 안에서 저장하면 이미 끝난 트랜잭션에 얹혀
 * 조용히 사라지는데(v1.22.0 에서 겪었다), 발송만 하므로 그 함정에 닿지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordResetMailSender {

    private static final String SUBJECT = "[킥오프] 비밀번호 재설정 인증번호";

    private final EmailClient emailClient;
    private final ServiceContactProperties contact;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(PasswordResetCodeIssuedEvent event) {
        try {
            // <b>실제로 주입된 어댑터</b>를 남긴다. 기동 로그 두 줄만으로는 어느 쪽이
            // 주입됐는지 확정할 수 없어서(둘 다 빈으로 뜬다) 조사에서 한 번 막혔다.
            // 이 한 줄이면 추론 없이 갈린다.
            //
            // 주소는 가린다. 이 경로는 "가입 안 된 주소로도 요청이 들어온다"(§3-3 은 존재를
            // 숨기려고 항상 204 다) — 원문을 남기면 <b>우리 회원도 아닌 사람의 이메일</b>이
            // 로그에 쌓인다. 도메인은 남으므로 발송 실패 조사에는 지장이 없다.
            log.info("재설정 메일 발송 시도 — adapter={} to={}",
                    emailClient.getClass().getSimpleName(), LogMask.email(event.email()));
            emailClient.send(event.email(), SUBJECT, body(event.code()));
        } catch (RuntimeException e) {
            // 로그가 유일한 흔적이다. 사용자는 204 를 받았고, 코드가 안 오면 재요청한다.
            // 예외를 통째로 찍지 않는다 — 제공자 예외의 메시지에는 응답 본문 원문이, SMTP 예외에는
            // 받는 주소가 실린다.
            log.warn("비밀번호 재설정 메일 발송 실패 — to={} {}", LogMask.email(event.email()),
                    ExternalFailure.describe(e));
        }
    }

    /**
     * 본문 (계약서 §3-3 — 「코드와 유효시간 안내」).
     *
     * <b>끝에 발신 전용 안내를 붙인다.</b> 보내는 주소({@code EMAIL_FROM})는 받지 않는
     * 주소라, 이 줄이 없으면 답장이 아무도 보지 않는 곳으로 가 그대로 사라진다. 그래서
     * 받는 주소를 함께 적는다 — 답장 주소 헤더는 지금 어댑터가 보내지 않으므로 본문이
     * 유일한 안내다.
     */
    private String body(String code) {
        return """
                킥오프 비밀번호 재설정 인증번호입니다.

                인증번호: %s

                앱의 비밀번호 재설정 화면에 위 번호를 입력해 주세요.
                이 번호는 10분 동안 유효합니다.

                본인이 요청하지 않았다면 이 메일은 무시하셔도 됩니다.
                비밀번호는 그대로 유지됩니다.

                이 메일은 발신 전용입니다. 문의는 앱 고객센터 또는 %s로 보내 주세요.
                """.formatted(code, contact.email());
    }
}
