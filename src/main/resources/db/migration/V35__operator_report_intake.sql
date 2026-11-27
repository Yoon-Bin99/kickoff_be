-- 운영자가 등록하는 신고와, 그 조치로 가려진 자리의 표시 (계약서 §7-2, v1.40.0).
--
-- V1~V34 는 이미 배포됐으므로 수정하지 않는다.

-- 들어온 경로. 기존 행은 전부 앱 안의 신고다.
--
-- <b>기본값을 두고 not null 로 둔다.</b> 비워 둘 수 있게 하면 "앱 신고"와 "이 칸이
-- 생기기 전의 행"이 한 모양이 되어, 자동 가림의 셈에서 어느 쪽인지 알 수 없다.
alter table reports add column source varchar(20) default 'APP' not null;

-- 접수 메모. 조치 메모(resolution_note)와 따로 둔다 — 한 칸에 담으면 조치할 때
-- 접수 메모가 덮인다.
alter table reports add column operator_note varchar(500);

-- 등록한 운영자. 접속기록에도 남지만 그쪽에는 조회 API 가 없어서, 신고함 화면만으로는
-- 누가 올린 건인지 알 수 없다.
alter table reports add column intake_operator_user_id bigint;

-- 이 가림이 운영자가 등록한 신고만으로 걸렸는지.
--
-- <b>왜 조치와 함께 남기는가.</b> 그릴 때 신고 표를 뒤져 판정할 수도 있지만, 신고 기록은
-- 보관 기간이 지나면 지워진다 — 그 뒤로는 같은 글의 표시 문구가 조용히 바뀐다.
-- 조치한 순간의 사실이라서 콘텐츠 쪽에 둔다.
alter table match_posts add column moderation_by_operator boolean default false not null;
alter table reviews add column moderation_by_operator boolean default false not null;
alter table teams add column introduction_moderation_by_operator boolean default false not null;

-- 접속기록에 대상 팀 (계약서 §7-2 — 명단 한 줄 삭제).
--
-- 그 조치를 가리키는 값이 (팀, 명단 줄) 한 쌍이고, 줄은 지워지면 사라져서 나중에 어느
-- 팀의 일이었는지 되짚을 수 없다. 팀이 없는 조치에서는 비어 있다.
alter table operator_audit_logs add column target_team_id bigint;
