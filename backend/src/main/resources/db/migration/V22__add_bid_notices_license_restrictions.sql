-- 나라장터 면허제한(getBidPblancListInfoLicenseLimit)을 공고에 저장한다 (EPIC-02-license-restriction).
-- NULL: 아직 받지 못함 (업종 제한 채점 제외)
-- {"groups": []}: 제한 없음
-- 그 외: 제한그룹 목록. 그룹끼리는 "또는", 같은 그룹 안의 면허는 "모두 필요"
-- 기존 industry_restriction(목록 API의 Y/N 표시)은 그대로 둔다.
ALTER TABLE bid_notices ADD COLUMN license_restrictions JSONB;
