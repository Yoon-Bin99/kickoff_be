package com.kickoff.be.errorlog.dto;

import com.kickoff.be.common.PageResponse;
import com.kickoff.be.errorlog.entity.ServerErrorGroup;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** {@code GET /api/admin/errors} 응답 (계약서 §7-3 「서버 오류 기록」, v1.43.0). */
public record ErrorLogResponse(
        OffsetDateTime generatedAt,
        int days,
        Summary summary,
        List<Day> daily,
        PageResponse<Group> groups
) {

    public record Summary(long errorCount, long warnCount, long groupCount, long overflowCount) {
    }

    public record Day(LocalDate date, long errorCount, long warnCount) {
    }

    public record Group(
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
            OffsetDateTime firstSeenAt,
            OffsetDateTime lastSeenAt,
            long totalCount,
            long periodCount,
            String lastVersion
    ) {

        public static Group of(ServerErrorGroup group, long periodCount) {
            return new Group(group.getId(), group.getLevel(), group.getExceptionClass(),
                    group.causeClassList(), group.getLocation(), group.frameList(),
                    group.getLogger(), group.getMessageTemplate(), group.getHttpMethod(),
                    group.getRoute(), group.getFirstSeenAt(), group.getLastSeenAt(),
                    group.getTotalCount(), periodCount, group.getLastVersion());
        }
    }
}
