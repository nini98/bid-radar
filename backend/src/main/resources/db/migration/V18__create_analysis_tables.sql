-- AI 문서 분석 테이블. 스키마는 Flyway만 바꾸고, analysis_jobs의 PENDING 생성 이후 상태와
-- 나머지 두 테이블의 데이터는 AI Worker가 쓴다 (docs/decisions/2026-12-14-ai-worker-db-access.md).

-- 분석 요청 1회 = 1행. 진행 상태는 이 테이블에만 둔다.
CREATE TABLE analysis_jobs (
    id            BIGSERIAL      NOT NULL,
    bid_notice_id BIGINT         NOT NULL,
    status        VARCHAR(20)    NOT NULL,
    error_message TEXT,
    input_tokens  INTEGER,
    output_tokens INTEGER,
    cost_usd      NUMERIC(10, 6),
    started_at    TIMESTAMPTZ,
    finished_at   TIMESTAMPTZ,
    created_at    TIMESTAMPTZ    NOT NULL,
    updated_at    TIMESTAMPTZ    NOT NULL,
    CONSTRAINT pk_analysis_jobs PRIMARY KEY (id),
    CONSTRAINT fk_analysis_jobs_bid_notice FOREIGN KEY (bid_notice_id) REFERENCES bid_notices (id),
    CONSTRAINT ck_analysis_jobs_status CHECK (
        status IN ('PENDING', 'ANALYZING', 'COMPLETED', 'PARTIAL', 'FAILED')
    )
);

CREATE INDEX idx_analysis_jobs_bid_notice_id ON analysis_jobs (bid_notice_id);

-- 같은 공고의 분석이 동시에 두 번 돌아 LLM 비용이 중복되는 것을 막는다.
CREATE UNIQUE INDEX uk_analysis_jobs_active_bid_notice ON analysis_jobs (bid_notice_id)
    WHERE status IN ('PENDING', 'ANALYZING');

-- 파일별 분석 결과. 작업마다 새 행을 쌓아 재분석 실패가 이전 성공 결과를 덮어쓰지 않게 한다.
CREATE TABLE document_analyses (
    id                         BIGSERIAL   NOT NULL,
    analysis_job_id            BIGINT      NOT NULL,
    bid_attachment_id          BIGINT      NOT NULL,
    status                     VARCHAR(20) NOT NULL,
    summary                    TEXT,
    qualification_requirements JSONB,
    required_documents         JSONB,
    risks                      JSONB,
    checklist                  JSONB,
    is_truncated               BOOLEAN     NOT NULL DEFAULT FALSE,
    model                      VARCHAR(100),
    prompt_version             VARCHAR(20),
    raw_response               TEXT,
    error_message              TEXT,
    created_at                 TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_document_analyses PRIMARY KEY (id),
    CONSTRAINT uk_document_analyses_job_attachment UNIQUE (analysis_job_id, bid_attachment_id),
    CONSTRAINT fk_document_analyses_analysis_job FOREIGN KEY (analysis_job_id) REFERENCES analysis_jobs (id),
    CONSTRAINT fk_document_analyses_bid_attachment FOREIGN KEY (bid_attachment_id) REFERENCES bid_attachments (id),
    CONSTRAINT ck_document_analyses_status_consistency CHECK (
        (status = 'SUCCESS' AND summary IS NOT NULL
            AND qualification_requirements IS NOT NULL AND required_documents IS NOT NULL
            AND risks IS NOT NULL AND checklist IS NOT NULL) OR
        (status = 'FAILED' AND error_message IS NOT NULL)
    )
);

CREATE INDEX idx_document_analyses_bid_attachment_id ON document_analyses (bid_attachment_id);

-- 공고 단위로 합친 최신 성공 결과. 실패한 작업은 이 테이블을 건드리지 않는다.
CREATE TABLE bid_analyses (
    id                         BIGSERIAL   NOT NULL,
    bid_notice_id              BIGINT      NOT NULL,
    analysis_job_id            BIGINT      NOT NULL,
    summary                    TEXT        NOT NULL,
    qualification_requirements JSONB       NOT NULL,
    required_documents         JSONB       NOT NULL,
    risks                      JSONB       NOT NULL,
    checklist                  JSONB       NOT NULL,
    analyzed_at                TIMESTAMPTZ NOT NULL,
    created_at                 TIMESTAMPTZ NOT NULL,
    updated_at                 TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_bid_analyses PRIMARY KEY (id),
    CONSTRAINT uk_bid_analyses_bid_notice UNIQUE (bid_notice_id),
    CONSTRAINT fk_bid_analyses_bid_notice FOREIGN KEY (bid_notice_id) REFERENCES bid_notices (id),
    CONSTRAINT fk_bid_analyses_analysis_job FOREIGN KEY (analysis_job_id) REFERENCES analysis_jobs (id)
);

CREATE INDEX idx_bid_analyses_analysis_job_id ON bid_analyses (analysis_job_id);
