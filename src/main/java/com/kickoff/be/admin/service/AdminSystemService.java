package com.kickoff.be.admin.service;

import com.kickoff.be.admin.dto.SystemStatusResponse;
import com.kickoff.be.admin.dto.SystemStatusResponse.Chat;
import com.kickoff.be.admin.dto.SystemStatusResponse.Integration;
import com.kickoff.be.admin.dto.SystemStatusResponse.Server;
import com.kickoff.be.admin.dto.SystemStatusResponse.Switches;
import com.kickoff.be.admin.dto.SystemStatusResponse.Weather;
import com.kickoff.be.admin.repository.AdminQueryRepository;
import com.kickoff.be.auth.service.SignupProperties;
import com.kickoff.be.chatlink.client.ChatLinkProperties;
import com.kickoff.be.email.client.EmailProperties;
import com.kickoff.be.holiday.client.HolidayProperties;
import com.kickoff.be.oauth.client.OAuthProperties;
import com.kickoff.be.operator.service.AdminDeletionProperties;
import com.kickoff.be.operator.service.OperatorTotpProperties;
import com.kickoff.be.place.client.PlaceProperties;
import com.kickoff.be.push.client.PushProperties;
import com.kickoff.be.sms.client.SmsProperties;
import com.kickoff.be.sms.client.SolapiProperties;
import com.kickoff.be.support.client.AiSupportProperties;
import com.kickoff.be.weather.client.WeatherProperties;
import com.kickoff.be.weather.service.WeatherCallBudget;
import com.kickoff.be.weather.service.WeatherStore;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 시스템 상태 (계약서 §7-3, v1.42.0). 캐시하지 않는다.
 *
 * <b>키 값은 어떤 형태로도 응답에 넣지 않는다</b> — 전체·일부·길이·해시 모두 금지다. 여기서 키를
 * 만지는 곳은 "비어 있지 않은가"를 묻는 {@link #present} 하나뿐이고, 그 결과(boolean)만 나간다.
 */
@Service
@RequiredArgsConstructor
public class AdminSystemService {

    /** 배포가 커밋 번호를 넣어 주는 환경변수 이름 (계약서 §7-3 {@code server.version}). */
    static final String VERSION_ENV = "APP_VERSION";

    private final Environment environment;
    private final ObjectProvider<Flyway> flyway;
    private final AdminQueryRepository queries;

    private final SignupProperties signup;
    private final SmsProperties sms;
    private final EmailProperties email;
    private final PushProperties push;
    private final AiSupportProperties aiSupport;
    private final AdminDeletionProperties adminDeletion;

    private final OAuthProperties oauth;
    private final PlaceProperties place;
    private final HolidayProperties holiday;
    private final WeatherProperties weather;
    private final SolapiProperties solapi;
    private final OperatorTotpProperties operatorTotp;
    private final ChatLinkProperties chatLink;

    private final WeatherStore weatherStore;
    private final WeatherCallBudget weatherBudget;

    @Transactional(readOnly = true)
    public SystemStatusResponse status() {
        OffsetDateTime now = OffsetDateTime.now(AdminDashboardService.SEOUL);
        return new SystemStatusResponse(server(now), switches(), integrations(),
                new Chat(queries.outboxPending(), queries.outboxDead(), queries.oldestPendingAt()),
                new Weather(weather.isConfigured(), weatherStore.lastStoredAt(),
                        weatherBudget.used()));
    }

    private Server server(OffsetDateTime now) {
        Instant started = Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime());
        OffsetDateTime startedAt = started.atZone(AdminDashboardService.SEOUL).toOffsetDateTime()
                .truncatedTo(ChronoUnit.SECONDS);
        long uptime = Math.max(0, Duration.between(started, now.toInstant()).getSeconds());
        return new Server(version(), startedAt, uptime, profile(), dbMigration());
    }

    /**
     * 돌고 있는 BE 의 커밋 번호. 배포가 환경변수 {@value #VERSION_ENV} 로 넣어 준다 — 이미지 빌드가
     * .git 을 빼고 하므로 빌드 안에서는 알 수 없다. 없으면 계약서대로 "알 수 없음"(null)이다.
     */
    private String version() {
        String value = environment.getProperty(VERSION_ENV);
        return present(value) ? value.strip() : null;
    }

    private String profile() {
        String[] active = environment.getActiveProfiles();
        return String.join(",", active.length > 0 ? active : environment.getDefaultProfiles());
    }

    /** 마지막으로 적용된 마이그레이션 버전. Flyway 를 쓰지 않거나 적용된 것이 없으면 null. */
    private String dbMigration() {
        Flyway instance = flyway.getIfAvailable();
        if (instance == null) {
            return null;
        }
        MigrationInfo current = instance.info().current();
        return current == null || current.getVersion() == null
                ? null : current.getVersion().getVersion();
    }

    private Switches switches() {
        return new Switches(
                signup.isOpen(),
                sms.enabled(),
                email.enabled(),
                push.enabled(),
                aiSupport.enabled(),
                environment.getProperty("kickoff.seed-data", Boolean.class, false),
                adminDeletion.isEnabled());
    }

    /** 순서와 항목은 계약서 §7-3 의 표 그대로다. 항목은 항상 전부 나간다. */
    private List<Integration> integrations() {
        return List.of(
                // 로그인은 아이디와 시크릿이 둘 다 있어야 "설정됨"이다(계약서 §7-3).
                new Integration("KAKAO_LOGIN", loginConfigured(oauth.kakao())),
                new Integration("NAVER_LOGIN", loginConfigured(oauth.naver())),
                new Integration("KAKAO_PLACE", place.isConfigured()),
                new Integration("KAKAO_HOLIDAY", holiday.isConfigured()),
                new Integration("KMA_WEATHER", weather.isConfigured()),
                new Integration("SMS", present(solapi.apiKey()) && present(solapi.apiSecret())),
                new Integration("EMAIL", emailConfigured()),
                new Integration("AI_SUPPORT", present(aiSupport.apiKey())),
                new Integration("OPERATOR_TOTP", operatorTotp.isConfigured()),
                new Integration("CHAT_INTERNAL", chatLink.hasSecret()));
    }

    private static boolean loginConfigured(OAuthProperties.Provider provider) {
        return provider != null && provider.isConfigured() && provider.hasSecret();
    }

    /** 메일 어댑터가 붙는 조건과 같다 — Brevo 키, 또는 SMTP 의 주소·계정·비밀번호 셋 다. */
    private boolean emailConfigured() {
        return present(environment.getProperty("kickoff.email.brevo.api-key"))
                || (present(environment.getProperty("spring.mail.host"))
                && present(environment.getProperty("spring.mail.username"))
                && present(environment.getProperty("spring.mail.password")));
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
