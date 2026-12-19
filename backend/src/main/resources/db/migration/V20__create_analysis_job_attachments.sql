-- 분석 요청마다 어떤 첨부파일을 어떤 순서로 분석할지 기록한다 (docs/tasks/EPIC-03-llm-analysis.md).
-- Spring Boot가 작업을 만들 때 받지 못한 파일까지 함께 쓰고, AI Worker는 읽기만 한다.
-- 받지 못한 파일은 AI Worker가 문서 실패로 남겨, 화면이 빠진 문서를 알릴 수 있다.
CREATE TABLE analysis_job_attachments (
    analysis_job_id   BIGINT      NOT NULL,
    bid_attachment_id BIGINT      NOT NULL,
    priority          SMALLINT    NOT NULL, -- 1이 가장 중요한 문서. 공고 요약을 고르는 기준이다
    created_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_analysis_job_attachments PRIMARY KEY (analysis_job_id, bid_attachment_id),
    CONSTRAINT uk_analysis_job_attachments_job_priority UNIQUE (analysis_job_id, priority),
    CONSTRAINT fk_analysis_job_attachments_analysis_job FOREIGN KEY (analysis_job_id) REFERENCES analysis_jobs (id),
    CONSTRAINT fk_analysis_job_attachments_bid_attachment FOREIGN KEY (bid_attachment_id) REFERENCES bid_attachments (id),
    CONSTRAINT ck_analysis_job_attachments_priority CHECK (priority >= 1)
);

CREATE INDEX idx_analysis_job_attachments_bid_attachment_id ON analysis_job_attachments (bid_attachment_id);

GRANT SELECT ON analysis_job_attachments TO bidradar_ai_worker;
