package com.kickoff.be.errorlog.service;

import com.kickoff.be.errorlog.capture.CapturedError;
import com.kickoff.be.errorlog.capture.ErrorCollector;
import com.kickoff.be.errorlog.entity.ServerErrorDaily;
import com.kickoff.be.errorlog.entity.ServerErrorGroup;
import com.kickoff.be.errorlog.repository.ServerErrorDailyRepository;
import com.kickoff.be.errorlog.repository.ServerErrorGroupRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 반영 한 번 분량을 한 트랜잭션으로 쓴다 — 중간에 실패하면 통째로 되돌아가고, 반영 작업이 모은 것을
 * 수집기에 되돌려 놓는다.
 *
 * 있는 줄은 읽어서 더하고 없으면 만든다. 지금 BE 는 하나만 돌아서 같은 줄을 동시에 쓰는 일이 없다.
 * 여럿으로 늘리면 이 자리를 데이터베이스의 병합 구문으로 바꿔야 한다.
 */
@Component
@RequiredArgsConstructor
public class JpaErrorLogStore implements ErrorLogStore {

    private final ServerErrorGroupRepository groupRepository;
    private final ServerErrorDailyRepository dailyRepository;

    @Override
    @Transactional
    public void write(ErrorCollector.Snapshot snapshot) {
        for (ErrorCollector.Pending kind : snapshot.groups()) {
            CapturedError latest = kind.latest();
            groupRepository.findById(latest.id()).ifPresentOrElse(
                    group -> group.add(latest, kind.firstSeenAt(), kind.count()),
                    () -> groupRepository.save(
                            ServerErrorGroup.first(latest, kind.firstSeenAt(), kind.count())));
            kind.perDay().forEach((day, count) ->
                    addDaily(latest.id(), day, latest.level(), count));
        }
        snapshot.overflow().forEach((key, count) ->
                addDaily(ServerErrorDaily.overflowId(key.level()), key.day(), key.level(), count));
    }

    private void addDaily(String groupId, LocalDate day, String level, long count) {
        dailyRepository.findById(new ServerErrorDaily.Key(groupId, day)).ifPresentOrElse(
                daily -> daily.add(count),
                () -> dailyRepository.save(new ServerErrorDaily(groupId, day, level, count)));
    }
}
