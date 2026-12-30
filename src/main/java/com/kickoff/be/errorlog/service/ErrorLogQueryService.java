package com.kickoff.be.errorlog.service;

import com.kickoff.be.common.BusinessException;
import com.kickoff.be.common.ErrorCode;
import com.kickoff.be.common.PageResponse;
import com.kickoff.be.errorlog.dto.ErrorLogResponse;
import com.kickoff.be.errorlog.dto.ErrorLogResponse.Day;
import com.kickoff.be.errorlog.dto.ErrorLogResponse.Group;
import com.kickoff.be.errorlog.dto.ErrorLogResponse.Summary;
import com.kickoff.be.errorlog.entity.ServerErrorGroup;
import com.kickoff.be.errorlog.repository.ErrorLogQueryRepository;
import com.kickoff.be.errorlog.repository.ErrorLogQueryRepository.DayLevelCount;
import com.kickoff.be.errorlog.repository.ErrorLogQueryRepository.GroupCount;
import com.kickoff.be.errorlog.repository.ServerErrorGroupRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code GET /api/admin/errors} (계약서 §7-3 「서버 오류 기록」, v1.43.0). 조회 전용, 캐시 없음.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ErrorLogQueryService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Set<Integer> DAYS = Set.of(1, 7, 30);
    private static final Set<String> LEVELS = Set.of("ERROR", "WARN");

    private final ErrorLogQueryRepository queryRepository;
    private final ServerErrorGroupRepository groupRepository;

    /**
     * 쿼리는 문자열로 받는다 — 형식이 틀린 값을 스프링이 먼저 400 으로 끊으면 운영자가 아닌
     * 사람도 403 대신 400 을 받는다. 검사는 문지기를 지난 뒤 여기서 한다.
     */
    public ErrorLogResponse list(String daysParam, String levelParam, String pageParam,
                                 String sizeParam) {
        int days = parseInt(daysParam, 7);
        if (!DAYS.contains(days)) {
            throw invalid();
        }
        String level = blank(levelParam) ? null : levelParam.strip();
        if (level != null && !LEVELS.contains(level)) {
            throw invalid();
        }
        int page = parseInt(pageParam, 0);
        int size = parseInt(sizeParam, 50);
        if (page < 0 || size < 1 || size > 100) {
            throw invalid();
        }

        OffsetDateTime now = OffsetDateTime.now(SEOUL);
        LocalDate today = now.toLocalDate();
        LocalDate from = today.minusDays(days - 1L);

        Map<LocalDate, long[]> perDay = new HashMap<>();
        long errorCount = 0;
        long warnCount = 0;
        for (DayLevelCount row : queryRepository.countPerDayAndLevel(from)) {
            long[] counts = perDay.computeIfAbsent(row.day(), day -> new long[2]);
            if ("WARN".equals(row.level())) {
                counts[1] += row.count();
                warnCount += row.count();
            } else {
                counts[0] += row.count();
                errorCount += row.count();
            }
        }
        List<Day> daily = new ArrayList<>(days);
        for (LocalDate day = from; !day.isAfter(today); day = day.plusDays(1)) {
            long[] counts = perDay.getOrDefault(day, new long[2]);
            daily.add(new Day(day, counts[0], counts[1]));
        }

        Summary summary = new Summary(errorCount, warnCount,
                queryRepository.countGroups(from, null), queryRepository.overflowCount(from));

        long total = queryRepository.countGroups(from, level);
        List<GroupCount> pageRows = total == 0 ? List.of()
                : queryRepository.pageGroups(from, level, page, size);
        Map<String, ServerErrorGroup> byId = groupRepository
                .findAllById(pageRows.stream().map(GroupCount::id).toList()).stream()
                .collect(Collectors.toMap(ServerErrorGroup::getId, Function.identity()));
        List<Group> content = pageRows.stream()
                .filter(row -> byId.containsKey(row.id()))
                .map(row -> Group.of(byId.get(row.id()), row.count()))
                .toList();

        return new ErrorLogResponse(now.truncatedTo(ChronoUnit.SECONDS), days, summary, daily,
                PageResponse.of(new PageImpl<>(content, PageRequest.of(page, size), total)));
    }

    private static int parseInt(String value, int fallback) {
        if (blank(value)) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw invalid();
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
}
