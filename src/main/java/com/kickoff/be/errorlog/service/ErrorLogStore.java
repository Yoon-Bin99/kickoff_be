package com.kickoff.be.errorlog.service;

import com.kickoff.be.errorlog.capture.ErrorCollector;

/** 모은 오류를 저장소에 반영한다. 반영 작업이 실패를 다루는 방식을 테스트하려고 나눠 둔다. */
@FunctionalInterface
public interface ErrorLogStore {

    void write(ErrorCollector.Snapshot snapshot);
}
