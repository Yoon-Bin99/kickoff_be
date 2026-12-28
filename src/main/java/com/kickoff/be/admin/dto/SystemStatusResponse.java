package com.kickoff.be.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 관리자 시스템 상태 (계약서 §7-3, v1.42.0).
 *
 * <b>키 값은 어떤 형태로도 싣지 않는다</b> — 전체·일부·길이·해시 모두. 연동은 "비어 있지 않다"는
 * boolean 하나뿐이고, 그 키가 실제로 통하는지는 말하지 않는다.
 */
public record SystemStatusResponse(
        Server server,
        Switches switches,
        List<Integration> integrations,
        Chat chat,
        Weather weather
) {

    /**
     * @param version     돌고 있는 BE 의 커밋 번호(짧은 형태). 알 수 없으면 null
     * @param dbMigration 마지막으로 적용된 DB 마이그레이션 버전. 마이그레이션을 쓰지 않으면 null
     */
    public record Server(String version, OffsetDateTime startedAt, long uptimeSeconds,
                         String profile, String dbMigration) {
    }

    public record Switches(boolean signupOpen, boolean sms, boolean email, boolean push,
                           boolean aiSupport, boolean seedData, boolean adminAccountDeletion) {
    }

    public record Integration(String key, boolean configured) {
    }

    public record Chat(long outboxPending, long outboxDead, OffsetDateTime oldestPendingAt) {
    }

    public record Weather(boolean configured, OffsetDateTime lastFetchedAt, long callsToday) {
    }
}
