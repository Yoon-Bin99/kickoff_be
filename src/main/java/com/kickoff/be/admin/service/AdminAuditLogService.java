package com.kickoff.be.admin.service;

import com.kickoff.be.admin.dto.AuditLogEntry;
import com.kickoff.be.common.BusinessException;
import com.kickoff.be.common.ErrorCode;
import com.kickoff.be.common.PageResponse;
import com.kickoff.be.operator.entity.OperatorAuditLog;
import com.kickoff.be.operator.repository.OperatorAuditLogRepository;
import com.kickoff.be.user.entity.User;
import com.kickoff.be.user.repository.UserRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 감사 기록 조회 (계약서 §7-3, v1.42.0). 읽기만 한다 — 이 API 로 기록을 고치거나 지울 수 없다.
 */
@Service
@RequiredArgsConstructor
public class AdminAuditLogService {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 50;
    private static final int MAX_SIZE = 100;

    private final OperatorAuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    /**
     * 값은 모두 문자열로 받아 여기서 검사한다(이유는 컨트롤러 주석). 빈 값은 생략과 같다.
     *
     * @param page           0부터, 기본 0
     * @param size           1~100, 기본 50
     * @param action         수행한 일의 문구. <b>완전히 같은 것만</b> — 목록 밖의 문구면 빈 결과다
     * @param operatorUserId 그 운영자 계정의 기록만
     * @param from           서울 기준 날짜 {@code YYYY-MM-DD}, 그날 0시부터(포함)
     * @param to             서울 기준 날짜 {@code YYYY-MM-DD}, 그날 끝까지(포함)
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogEntry> list(String pageParam, String sizeParam, String action,
                                            String operatorUserIdParam, String from, String to) {
        long page = number(pageParam, DEFAULT_PAGE);
        long size = number(sizeParam, DEFAULT_SIZE);
        if (page < 0 || page > Integer.MAX_VALUE || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        Long operatorUserId = blank(operatorUserIdParam) ? null : number(operatorUserIdParam, 0);
        LocalDate fromDate = date(from);
        LocalDate toDate = date(to);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }

        Specification<OperatorAuditLog> spec = (root, query, cb) -> cb.conjunction();
        if (action != null && !action.isEmpty()) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("action"), action));
        }
        if (operatorUserId != null) {
            spec = spec.and((root, query, cb) ->
                    cb.equal(root.get("operatorUserId"), operatorUserId));
        }
        if (fromDate != null) {
            OffsetDateTime start = startOf(fromDate);
            spec = spec.and((root, query, cb) ->
                    cb.greaterThanOrEqualTo(root.get("createdAt"), start));
        }
        if (toDate != null) {
            // 끝 날짜를 포함하려고 다음 날 0시 "미만"으로 자른다.
            OffsetDateTime end = startOf(toDate.plusDays(1));
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("createdAt"), end));
        }

        Page<OperatorAuditLog> logs = auditLogRepository.findAll(spec, PageRequest.of((int) page,
                (int) size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        Map<Long, String> nicknames = nicknamesOf(logs);
        return PageResponse.of(logs, log -> AuditLogEntry.of(log,
                log.getOperatorUserId() == null ? null : nicknames.get(log.getOperatorUserId())));
    }

    /** 한 페이지의 운영자 별명을 한 번에 — 줄마다 찾으면 N+1 이다. 지금 별명이다. */
    private Map<Long, String> nicknamesOf(Page<OperatorAuditLog> logs) {
        Set<Long> ids = logs.getContent().stream()
                .map(OperatorAuditLog::getOperatorUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getNickname, (a, b) -> a));
    }

    private static long number(String value, long fallback) {
        if (blank(value)) {
            return fallback;
        }
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static LocalDate date(String value) {
        if (blank(value)) {
            return null;
        }
        // YYYY-MM-DD 만 받는다. LocalDate.parse 는 ISO 형식을 엄격하게 본다(2026-1-5 는 실패).
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(AdminDashboardService.SEOUL).toOffsetDateTime();
    }
}
