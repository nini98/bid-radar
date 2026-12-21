-- Issue #95: 문서별 결과를 이어 붙이지 않고, 모든 문서를 한 번에 읽어 공고 단위로 정리한다.

-- report: 화면 구성(한눈에 보기, 탈락 조건, 평가, 일정, 서류 등)대로 정리한 결과.
-- 예전 방식 컬럼(summary와 목록 4개)은 데이터를 지우지 않고 남겨 두되 새로 쓰지 않는다.
-- report가 null이면 예전 방식 결과이고, 화면은 다시 분석하도록 안내한다.
ALTER TABLE bid_analyses
    ADD COLUMN report JSONB,
    ALTER COLUMN summary DROP NOT NULL,
    ALTER COLUMN qualification_requirements DROP NOT NULL,
    ALTER COLUMN required_documents DROP NOT NULL,
    ALTER COLUMN risks DROP NOT NULL,
    ALTER COLUMN checklist DROP NOT NULL;

ALTER TABLE bid_analyses
    ADD CONSTRAINT ck_bid_analyses_has_result CHECK (
        report IS NOT NULL
        OR (summary IS NOT NULL
            AND qualification_requirements IS NOT NULL AND required_documents IS NOT NULL
            AND risks IS NOT NULL AND checklist IS NOT NULL)
    );

-- 파일별 결과는 이제 파일을 읽었는지(SUCCESS/FAILED)와 잘림 여부만 기록한다.
ALTER TABLE document_analyses
    DROP CONSTRAINT ck_document_analyses_status_consistency;

ALTER TABLE document_analyses
    ADD CONSTRAINT ck_document_analyses_status_consistency CHECK (
        status = 'SUCCESS' OR (status = 'FAILED' AND error_message IS NOT NULL)
    );

-- Claude를 작업당 한 번 호출하므로 호출 정보를 작업에 남긴다.
-- raw_response는 응답이 잘렸거나 형식이 틀려 실패했을 때만 채운다.
ALTER TABLE analysis_jobs
    ADD COLUMN model          VARCHAR(100),
    ADD COLUMN prompt_version VARCHAR(20),
    ADD COLUMN raw_response   TEXT;

GRANT UPDATE (model, prompt_version, raw_response) ON analysis_jobs TO bidradar_ai_worker;
