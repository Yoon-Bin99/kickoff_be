package com.kickoff.be.verification.controller;

import com.kickoff.be.auth.jwt.LoginUser;
import com.kickoff.be.user.entity.User;
import com.kickoff.be.verification.dto.PhoneVerificationConfirmRequest;
import com.kickoff.be.verification.dto.PhoneVerificationRequest;
import com.kickoff.be.verification.dto.VerificationTokenResponse;
import com.kickoff.be.verification.service.PhoneVerificationService;
import com.kickoff.be.common.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 전화번호 문자 인증 (계약서 §3-2, v1.15.0). 둘 다 인증 불필요 — 가입 전에 부르는 API 다.
 *
 * <b>인증 불필요가 기능 요건이기도 하다.</b> FE 는 이 경로를 헤더 없이 호출해서 401 이
 * 오면 "§3-2 를 모르는 옛 서버"로 판정한다 (계약서 §3-2 구버전 클라이언트 감지).
 * 신버전이 여기서 401 을 내면 그 판정이 뒤집혀, FE 가 멀쩡한 서버를 옛 서버로 보고
 * 인증 UI 를 감춘다. SecurityConfig 의 permitAll 이 빠지면 그 상태가 된다.
 */
@RestController
@RequestMapping("/api/auth/phone/verifications")
@RequiredArgsConstructor
public class PhoneVerificationController {

    private final PhoneVerificationService verificationService;

    /**
     * 204 다 — 코드는 절대 응답에 싣지 않는다 (계약서 §3-2).
     *
     * 요청자 IP 를 함께 넘긴다. 번호당 한도만으로는 번호를 바꿔 가며 무제한으로 부를 수
     * 있어서, 요청자 축 한도를 하나 더 건다. IP 를 뽑는 일은 서블릿에 묶여 있으므로
     * 컨트롤러에서 하고, 서비스는 문자열만 받는다.
     */
    /**
     * 가입 스위치는 <b>로그인했는지</b>로 갈린다 (계약서 §3, v1.41.0).
     *
     * 이 경로 하나가 두 가지 일을 한다 — 가입하려는 사람의 번호 인증과, 이미 가입한
     * 사람의 번호 변경. 가입을 닫는 동안 막을 것은 앞쪽뿐이라, 토큰이 실려 왔는지로
     * 가른다({@code @LoginUser} 는 로그인하지 않은 요청에 null 이다).
     *
     * 이 경로는 인증 없이도 열려 있어야 하므로({@code permitAll}, 위 javadoc) 여기서
     * 토큰을 요구할 수는 없다. 그래서 "있으면 번호 변경, 없으면 가입"으로 본다.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(@Valid @RequestBody PhoneVerificationRequest request,
                     @LoginUser User user,
                     HttpServletRequest httpRequest) {
        verificationService.send(request.phone(), ClientIp.of(httpRequest), user == null);
    }

    @PostMapping("/confirm")
    public ResponseEntity<VerificationTokenResponse> confirm(
            @Valid @RequestBody PhoneVerificationConfirmRequest request) {
        return ResponseEntity.ok(verificationService.confirm(request.phone(), request.code()));
    }
}
