package com.kickoff.be.errorlog.capture;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 지금 스레드가 처리하던 요청의 메서드와 경로 <b>패턴</b> (계약서 §7-3 「서버 오류 기록」).
 *
 * 패턴({@code /api/teams/{teamId}})은 스프링이 요청을 컨트롤러에 맞출 때 요청 속성에 적어 둔다.
 * 로그는 같은 스레드에서 남으므로 그 자리에서 바로 읽는다 — MDC 처럼 넣고 지울 상태가 없어
 * 다른 요청으로 새어 나갈 일도 없다.
 *
 * <b>실제 주소는 읽지 않는다.</b> 번호가 든 주소({@code /api/teams/42})와 쿼리는 값이다. 패턴이
 * 아직 정해지지 않은 단계(필터 등)면 경로는 비워 둔다. 요청 밖(스케줄·비동기 스레드)이면 둘 다
 * 비어 있다.
 */
public final class RequestRoute {

    private RequestRoute() {
    }

    public record Http(String method, String route) {

        public static final Http NONE = new Http(null, null);
    }

    public static Http current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) {
            return Http.NONE;
        }
        HttpServletRequest request = servlet.getRequest();
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return new Http(request.getMethod(), pattern instanceof String route ? route : null);
    }
}
