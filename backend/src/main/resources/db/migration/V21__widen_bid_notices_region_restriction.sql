-- 참가가능지역(getBidPblancListInfoPrtcptPsblRgn)은 공고 하나에 지역이 34곳까지 와서 100자에 들어가지 않는다
-- (docs/tasks/EPIC-02-region-restriction.md). 지역 이름을 ", "로 이어 붙여 저장한다.
-- NULL은 아직 정보를 받지 못함(채점 제외), 빈 문자열은 지역 제한 없음이다.
ALTER TABLE bid_notices ALTER COLUMN region_restriction TYPE TEXT;
