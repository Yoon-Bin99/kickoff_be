package com.kickoff.be.config;

import com.kickoff.be.errorlog.capture.CapturedError;
import com.kickoff.be.errorlog.capture.ErrorCollector;
import com.kickoff.be.errorlog.repository.ServerErrorGroupRepository;
import com.kickoff.be.errorlog.service.ErrorLogStore;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 서버 오류 기록 화면용 <b>개발</b> 시드 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
 *
 * 로컬 서버는 오류가 거의 나지 않아 화면이 늘 비어 있다. 그래서 지어낸 종류 여섯 개(ERROR 셋,
 * WARN 셋)를 며칠에 걸쳐 넣는다. <b>전부 지어낸 것이다</b> — 실제로 난 오류가 아니다.
 *
 * {@code SeoulStadiumDevSeed} 와 같은 조건이다 — 시드 플래그에 더해 dev 프로파일까지 요구해,
 * 운영에서는 플래그를 켜도 들어가지 않는다. 운영 화면에 가짜 오류가 보이면 진짜 오류와 구별할 수
 * 없다.
 */
@Slf4j
@Component
@Profile("dev")
@ConditionalOnProperty(name = "kickoff.seed-data", havingValue = "true")
@RequiredArgsConstructor
public class ServerErrorDevSeed implements ApplicationRunner {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String VERSION = "dev";

    private final ServerErrorGroupRepository groupRepository;
    private final ErrorLogStore store;

    /** 지어낸 종류 하나와, 며칠 전에 몇 건씩 났는지. */
    private record Kind(CapturedError template, int[][] daysAgoAndCounts) {
    }

    @Override
    public void run(ApplicationArguments args) {
        if (groupRepository.count() > 0) {
            log.info("서버 오류 기록 개발 시드 생략 — 이미 기록이 있다");
            return;
        }
        ErrorCollector collector = new ErrorCollector();
        OffsetDateTime now = OffsetDateTime.now(SEOUL).truncatedTo(ChronoUnit.SECONDS);
        for (Kind kind : kinds()) {
            for (int[] entry : kind.daysAgoAndCounts()) {
                for (int i = 0; i < entry[1]; i++) {
                    OffsetDateTime at = now.minusDays(entry[0]).minusMinutes(7L * i + entry[0]);
                    collector.record(at(kind.template(), at));
                }
            }
        }
        store.write(collector.drain());
        log.info("서버 오류 기록 개발 시드 완료 — 지어낸 종류 {}개", kinds().size());
    }

    private static List<Kind> kinds() {
        return List.of(
                // 요청 처리 중 처리되지 않은 예외 — 경로 패턴이 붙는다
                new Kind(error("de5eed00000000a1", "ERROR",
                        "java.lang.IllegalStateException", List.of(),
                        "com.kickoff.be.post.service.PostService.update:212",
                        List.of("com.kickoff.be.post.service.PostService.update:212",
                                "com.kickoff.be.post.controller.PostController.update:88"),
                        "com.kickoff.be.common.ApiExceptionHandler", "처리되지 않은 예외",
                        "PATCH", "/api/posts/{postId}"),
                        new int[][] {{6, 2}, {3, 1}, {0, 3}}),
                // 스케줄 작업의 라이브러리 ERROR — 문장 틀이 없다
                new Kind(error("de5eed00000000a2", "ERROR",
                        "org.springframework.dao.DataAccessResourceFailureException",
                        List.of("java.net.ConnectException"),
                        "com.kickoff.be.weather.service.WeatherScheduler.refresh:64",
                        List.of("com.kickoff.be.weather.service.WeatherScheduler.refresh:64"),
                        "org.springframework.scheduling.support.TaskUtils$LoggingErrorHandler",
                        null, null, null),
                        new int[][] {{9, 4}, {8, 1}}),
                // 예외 없이 남긴 ERROR — 위치는 로그를 남긴 자리
                new Kind(error("de5eed00000000a3", "ERROR", null, List.of(),
                        "com.kickoff.be.chatlink.service.ChatOutboxDispatcher.dispatch:235",
                        List.of("com.kickoff.be.chatlink.service.ChatOutboxDispatcher.dispatch:235"),
                        "com.kickoff.be.chatlink.service.ChatOutboxDispatcher",
                        "채팅 이벤트를 {}회 거절당해 더 보내지 않는다 — eventId={}, type={}, 응답 {}{}",
                        null, null),
                        new int[][] {{1, 1}}),
                new Kind(error("de5eed00000000b1", "WARN", null, List.of(),
                        "com.kickoff.be.place.client.KakaoPlaceSearchClient.search:71",
                        List.of("com.kickoff.be.place.client.KakaoPlaceSearchClient.search:71",
                                "com.kickoff.be.place.controller.PlaceController.search:33"),
                        "com.kickoff.be.place.client.KakaoPlaceSearchClient",
                        "카카오 장소 검색 실패 — {}", "GET", "/api/places/search"),
                        new int[][] {{5, 6}, {4, 2}, {2, 9}, {0, 1}}),
                new Kind(error("de5eed00000000b2", "WARN", null, List.of(),
                        "com.kickoff.be.weather.service.WeatherFetcher.fetch:90",
                        List.of("com.kickoff.be.weather.service.WeatherFetcher.fetch:90"),
                        "com.kickoff.be.weather.service.WeatherFetcher",
                        "날씨 받아 오기 실패 ({}) — {}", null, null),
                        new int[][] {{12, 3}, {7, 2}, {1, 5}}),
                new Kind(error("de5eed00000000b3", "WARN",
                        "org.springframework.web.client.ResourceAccessException",
                        List.of("java.net.SocketTimeoutException"),
                        "com.kickoff.be.push.service.PushEventListener.onPush:58",
                        List.of("com.kickoff.be.push.service.PushEventListener.onPush:58"),
                        "com.kickoff.be.push.service.PushEventListener",
                        "푸시 처리 실패 — type={}, userId={}", null, null),
                        new int[][] {{0, 2}}));
    }

    private static CapturedError error(String id, String level, String exceptionClass,
                                       List<String> causes, String location, List<String> frames,
                                       String logger, String template, String method,
                                       String route) {
        return new CapturedError(id, level, exceptionClass, causes, location, frames, logger,
                template, method, route, OffsetDateTime.now(SEOUL), VERSION);
    }

    private static CapturedError at(CapturedError template, OffsetDateTime occurredAt) {
        return new CapturedError(template.id(), template.level(), template.exceptionClass(),
                template.causeClasses(), template.location(), template.frames(), template.logger(),
                template.messageTemplate(), template.httpMethod(), template.route(), occurredAt,
                template.version());
    }
}
