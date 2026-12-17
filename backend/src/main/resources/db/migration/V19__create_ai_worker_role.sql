-- AI Worker 전용 DB 계정. "분석 테이블에만 쓴다"는 규칙을 코드가 아니라 DB 권한으로 지킨다
-- (docs/decisions/2026-12-14-ai-worker-db-access.md).
-- 계정은 DB가 아니라 PostgreSQL 서버 단위라, 같은 서버의 다른 DB에서 이미 만들었을 수 있다.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'bidradar_ai_worker') THEN
        CREATE ROLE bidradar_ai_worker;
    END IF;
END
$$;

-- 비밀번호에 작은따옴표가 있어도 되도록 달러 인용으로 받아 %L로 넣는다.
-- Flyway는 '$' 바로 뒤의 자리표시자를 치환하지 못해서, 앞에 공백을 한 칸 두고 떼어낸다.
DO $$
BEGIN
    EXECUTE format('ALTER ROLE bidradar_ai_worker WITH LOGIN PASSWORD %L',
                   substr($pw$ ${aiWorkerDbPassword}$pw$, 2));
END
$$;

GRANT USAGE ON SCHEMA public TO bidradar_ai_worker;

-- 분석할 공고와 첨부파일 위치만 읽는다.
GRANT SELECT ON bid_notices, bid_attachments TO bidradar_ai_worker;

-- 작업은 Spring Boot가 만들고, AI Worker는 진행 상태와 사용량만 바꾼다.
GRANT SELECT ON analysis_jobs TO bidradar_ai_worker;
GRANT UPDATE (status, error_message, input_tokens, output_tokens, cost_usd, started_at, finished_at, updated_at)
    ON analysis_jobs TO bidradar_ai_worker;

-- 파일별 결과는 쌓기만 하고, 공고 단위 결과는 새 성공 결과로 바꾼다.
GRANT SELECT, INSERT ON document_analyses TO bidradar_ai_worker;
GRANT SELECT, INSERT, UPDATE ON bid_analyses TO bidradar_ai_worker;
GRANT USAGE ON SEQUENCE document_analyses_id_seq, bid_analyses_id_seq TO bidradar_ai_worker;
