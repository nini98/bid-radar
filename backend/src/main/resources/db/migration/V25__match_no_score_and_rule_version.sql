-- Issue #92: 회사가 적은 조건만 채점하고, 채점할 조건이 없으면 "점수 없음"으로 둔다.
-- 점수 없음은 계산이 성공한 결과이므로 status=SUCCESS에 total_score·grade가 모두 null이다.
-- 총점과 등급은 함께 있거나 함께 없어야 한다. FAILED 조건은 V16 그대로다.
ALTER TABLE bid_match_results
    DROP CONSTRAINT ck_bid_match_results_status_consistency;

ALTER TABLE bid_match_results
    ADD CONSTRAINT ck_bid_match_results_status_consistency CHECK (
        (status = 'SUCCESS' AND (total_score IS NULL) = (grade IS NULL)) OR
        (status = 'FAILED' AND total_score IS NULL AND grade IS NULL
            AND score_tech IS NULL AND score_region IS NULL
            AND score_budget IS NULL AND score_business IS NULL
            AND matched_keywords IS NULL AND score_reason IS NULL)
    );

-- 어떤 채점 규칙 버전으로 계산한 결과인지. 기존 결과는 버전 1이고, 서버 시작 시 현재 버전으로 다시 계산된다.
-- 기본값은 기존 행을 채우는 데만 쓰고 지운다. 새 행은 애플리케이션이 반드시 버전을 넣는다.
ALTER TABLE bid_match_results
    ADD COLUMN rule_version INTEGER NOT NULL DEFAULT 1;

ALTER TABLE bid_match_results
    ALTER COLUMN rule_version DROP DEFAULT;
