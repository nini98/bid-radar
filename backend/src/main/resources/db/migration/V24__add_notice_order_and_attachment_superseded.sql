-- 변경·취소공고 반영 (EPIC-04-notice-revision, Issue #76).
-- bid_notices.notice_order: 저장된 내용의 공고 차수(bidNtceOrd). 더 큰 차수를 받을 때만 공고 내용을 바꾼다.
--   기존 공고는 저장할 때 받은 원본 데이터(raw_data)의 차수로 채운다.
-- bid_attachments.superseded: 변경공고로 바뀌기 전 차수의 첨부. 이전 AI 분석 결과가 참조하므로 지우지 않고,
--   상세 화면 첨부 목록과 분석 대상에서만 뺀다.
ALTER TABLE bid_notices ADD COLUMN notice_order INTEGER NOT NULL DEFAULT 0;

UPDATE bid_notices
SET notice_order = (raw_data ->> 'bidNtceOrd')::INTEGER
WHERE raw_data ->> 'bidNtceOrd' ~ '^[0-9]{1,9}$';

-- 처음 받은 행이 취소공고였던 공고는 지금까지 진행 중으로 남아 있었다
UPDATE bid_notices
SET status = 'CANCELED'
WHERE status = 'OPEN'
  AND raw_data ->> 'ntceKindNm' = '취소공고';

ALTER TABLE bid_attachments ADD COLUMN superseded BOOLEAN NOT NULL DEFAULT FALSE;
