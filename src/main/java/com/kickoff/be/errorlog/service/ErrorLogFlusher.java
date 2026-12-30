package com.kickoff.be.errorlog.service;

import com.kickoff.be.errorlog.capture.ErrorCollector;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 메모리에 모은 오류를 1분마다 저장소에 반영한다 (계약서 §7-3 「정확도」).
 *
 * <b>이 작업은 실패해도 아무것도 던지지 않고, 아무 로그도 남기지 않는다.</b> DB 가 죽어서 오류가
 * 나는 때가 바로 반영이 실패하는 때다 — 거기서 ERROR 를 남기면 그것이 다시 기록 대상이 되어
 * 끝없이 되먹는다. 그래서 반영하는 동안 이 스레드의 로그는 수집기가 무시하고({@link
 * ErrorCollector#runSuppressed}), 실패하면 모은 것을 되돌려 놓고 다음 주기에 다시 시도한다.
 *
 * test 프로파일에서는 스케줄러가 꺼져 있어 테스트가 {@link #flush()} 를 직접 부른다.
 */
@Component
@RequiredArgsConstructor
public class ErrorLogFlusher {

    private final ErrorLogStore store;

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void flush() {
        ErrorCollector collector = ErrorCollector.global();
        ErrorCollector.runSuppressed(() -> {
            ErrorCollector.Snapshot snapshot = collector.drain();
            if (snapshot.isEmpty()) {
                return;
            }
            try {
                store.write(snapshot);
            } catch (RuntimeException failed) {
                collector.restore(snapshot);
            }
        });
    }
}
