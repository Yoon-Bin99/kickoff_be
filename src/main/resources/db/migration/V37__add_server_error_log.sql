-- 서버 오류 기록 (계약서 §7-3 「서버 오류 기록」, v1.43.0).
--
-- 오류 한 건마다 한 줄이 아니라 "종류" 한 줄과 "종류·날짜별 건수" 한 줄씩이다. 오류가 몰려도
-- 줄 수가 늘지 않는다.
--
-- 값이 섞일 수 있는 것(값이 끼워진 문장, 로그 인자, 예외 메시지, 실제 주소·쿼리·본문, 이용자 번호,
-- IP)은 담을 칸이 없다. 예외는 클래스 이름만, 문장은 틀만(우리 코드의 로그일 때만) 남는다.

create table server_error_groups (
    id               varchar(16)   not null primary key,  -- 종류의 지문(아래 칸들로만 만든다)
    error_level      varchar(5)    not null,              -- ERROR / WARN
    exception_class  varchar(255),
    cause_classes    varchar(1300) not null,              -- 줄바꿈으로 이은 클래스 이름(최대 5개)
    location         varchar(500),
    frames           varchar(2600) not null,              -- 줄바꿈으로 이은 우리 코드 프레임(최대 5개)
    logger           varchar(255)  not null,
    message_template varchar(200),
    http_method      varchar(10),
    route            varchar(255),                        -- 경로 패턴. 실제 주소가 아니다
    first_seen_at    timestamp(6)  not null,
    last_seen_at     timestamp(6)  not null,
    total_count      bigint        not null,
    last_version     varchar(64)
);

create index idx_server_error_groups_last_seen on server_error_groups (last_seen_at);

-- 종류·날짜(서울)별 건수. 상한을 넘어 묶지 못한 오류는 group_id 를 'overflow-error' /
-- 'overflow-warn' 으로 두고 건수만 센다 — 그래서 종류 표를 참조하는 외래키를 두지 않는다.
create table server_error_daily (
    group_id    varchar(16) not null,
    occurred_on date        not null,
    error_level varchar(5)  not null,
    event_count bigint      not null,
    primary key (group_id, occurred_on)
);

create index idx_server_error_daily_occurred_on on server_error_daily (occurred_on);
