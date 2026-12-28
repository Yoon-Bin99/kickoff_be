-- 매칭 신청이 수락된 시각 (계약서 §7-3, v1.42.0 — 관리자 대시보드의 성사 통계).
--
-- V1~V35 는 이미 배포됐으므로 수정하지 않는다.
--
-- 기간별 성사 수를 "수락된 날" 기준으로 세려면 그 시각이 따로 있어야 한다. updated_at 은
-- 입금 확인처럼 수락 뒤의 변경에도 움직여서 기준으로 쓸 수 없다.
alter table match_requests add column accepted_at timestamp(6);

-- 이 열이 생기기 전에 수락된 행은 그 행의 마지막 수정 시각으로 채운다(계약서 §7-3).
-- 정확한 수락 시각은 남아 있지 않다 — 가장 가까운 값이다.
update match_requests set accepted_at = updated_at where status = 'ACCEPTED';

create index idx_match_requests_accepted_at on match_requests (accepted_at);
