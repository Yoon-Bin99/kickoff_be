package com.kickoff.be.admin.controller;

import com.kickoff.be.admin.dto.AuditLogEntry;
import com.kickoff.be.admin.dto.DashboardResponse;
import com.kickoff.be.admin.dto.SystemStatusResponse;
import com.kickoff.be.admin.service.AdminAuditLogService;
import com.kickoff.be.admin.service.AdminDashboardService;
import com.kickoff.be.admin.service.AdminSystemService;
import com.kickoff.be.auth.jwt.LoginUser;
import com.kickoff.be.common.PageResponse;
import com.kickoff.be.errorlog.dto.ErrorLogResponse;
import com.kickoff.be.errorlog.service.ErrorLogQueryService;
import com.kickoff.be.operator.service.OperatorGuard;
import com.kickoff.be.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 페이지 — 대시보드·감사 기록·시스템 상태 (계약서 §7-3, v1.42.0). 셋 다 조회 전용이다.
 *
 * <b>모든 호출이 먼저 {@link OperatorGuard} 를 지난다.</b> 그 순서가 중요하다 — 운영자 계정이
 * 아니면 접속기록을 남기기 <b>전에</b> 403 으로 끝난다. 그래야 일반 이용자의 IP 가 접속기록에
 * 쌓이지 않는다. 요청 값 검사(400)도 그 뒤에 한다.
 */
@RestController
@RequiredArgsConstructor
public class AdminController {

    /** 접속기록에 적는 문구 (계약서 §7-3 「수행한 일 문구」 표). 띄어쓰기까지 표와 같아야 한다. */
    static final String DASHBOARD = "대시보드 열람";
    static final String AUDIT_LOGS = "감사 기록 열람";
    static final String SYSTEM = "시스템 상태 열람";
    static final String ERRORS = "오류 기록 열람";

    private final OperatorGuard operatorGuard;
    private final AdminDashboardService dashboardService;
    private final AdminAuditLogService auditLogService;
    private final AdminSystemService systemService;
    private final ErrorLogQueryService errorLogQueryService;

    @GetMapping("/api/admin/dashboard")
    public ResponseEntity<DashboardResponse> dashboard(@LoginUser User user) {
        operatorGuard.require(user, DASHBOARD, null, null);
        return ResponseEntity.ok(dashboardService.dashboard());
    }

    /**
     * 날짜와 운영자 번호를 문자열로 받는 이유: 형식이 틀린 값을 스프링이 먼저 400 으로 끊으면
     * 운영자가 아닌 사람도 403 대신 400 을 받는다. 검사는 문지기를 지난 뒤 서비스가 한다.
     */
    @GetMapping("/api/admin/audit-logs")
    public ResponseEntity<PageResponse<AuditLogEntry>> auditLogs(
            @LoginUser User user,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String operatorUserId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        operatorGuard.require(user, AUDIT_LOGS, null, null);
        return ResponseEntity.ok(auditLogService.list(page, size, action, operatorUserId,
                from, to));
    }

    @GetMapping("/api/admin/system")
    public ResponseEntity<SystemStatusResponse> system(@LoginUser User user) {
        operatorGuard.require(user, SYSTEM, null, null);
        return ResponseEntity.ok(systemService.status());
    }

    /**
     * 서버 오류 기록 (v1.43.0). 쿼리를 문자열로 받는 이유는 감사 기록과 같다 — 운영자 검사가 먼저다.
     */
    @GetMapping("/api/admin/errors")
    public ResponseEntity<ErrorLogResponse> errors(
            @LoginUser User user,
            @RequestParam(required = false) String days,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size) {
        operatorGuard.require(user, ERRORS, null, null);
        return ResponseEntity.ok(errorLogQueryService.list(days, level, page, size));
    }
}
