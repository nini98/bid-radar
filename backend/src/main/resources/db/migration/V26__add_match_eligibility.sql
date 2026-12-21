-- Issue #92 원칙 2: 참가 자격(지역·면허 제한)을 점수에서 분리해 따로 판정한다.
-- eligibility는 최종 판정(목록 필터·정렬용), eligibility_checks는 지역·면허별 판정과 이유 목록이다.
-- 채점 규칙 버전 2 이하 결과와 계산 실패(FAILED)는 둘 다 null이다. 버전 2 이하는 서버 시작 시 다시 계산되며 채워진다.
ALTER TABLE bid_match_results
    ADD COLUMN eligibility VARCHAR(20),
    ADD COLUMN eligibility_checks JSONB;

ALTER TABLE bid_match_results
    ADD CONSTRAINT ck_bid_match_results_eligibility
        CHECK (eligibility IN ('ELIGIBLE', 'NEEDS_CHECK', 'INELIGIBLE')),
    ADD CONSTRAINT ck_bid_match_results_eligibility_consistency CHECK (
        (eligibility IS NULL) = (eligibility_checks IS NULL)
        AND (status <> 'FAILED' OR eligibility IS NULL)
        AND (status <> 'SUCCESS' OR rule_version < 3 OR eligibility IS NOT NULL)
    );
