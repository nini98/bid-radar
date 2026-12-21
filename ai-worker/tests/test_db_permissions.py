"""AI Worker DB 계정이 분석 테이블에만 쓸 수 있는지 확인한다 (V19)."""

import pytest
from sqlalchemy import text
from sqlalchemy.exc import ProgrammingError

from app.config import get_settings
from app.database import create_db_engine


@pytest.fixture
def worker_conn():
    engine = create_db_engine(get_settings())
    with engine.connect() as conn:
        yield conn
        conn.rollback()
    engine.dispose()


@pytest.fixture
def ids(admin_conn):
    """Spring Boot가 만드는 공고, 첨부파일, 분석 작업을 준비하고 끝나면 지운다.

    worker_conn과 함께 쓸 때는 ids를 먼저 받는다. 그래야 worker_conn이 먼저 닫혀 행 잠금이 풀린다.
    """
    notice_id = admin_conn.execute(
        "INSERT INTO bid_notices"
        " (external_notice_id, source, title, status, collected_at, created_at, updated_at)"
        " VALUES ('T-1', 'G2B', '테스트 공고', 'OPEN', now(), now(), now()) RETURNING id"
    ).fetchone()[0]
    attachment_id = admin_conn.execute(
        "INSERT INTO bid_attachments (bid_notice_id, file_name, created_at, updated_at)"
        " VALUES (%s, '제안요청서.pdf', now(), now()) RETURNING id",
        (notice_id,),
    ).fetchone()[0]
    job_id = admin_conn.execute(
        "INSERT INTO analysis_jobs (bid_notice_id, status, created_at, updated_at)"
        " VALUES (%s, 'PENDING', now(), now()) RETURNING id",
        (notice_id,),
    ).fetchone()[0]
    admin_conn.commit()
    yield {"notice": notice_id, "attachment": attachment_id, "job": job_id}
    admin_conn.execute("DELETE FROM analysis_job_attachments WHERE analysis_job_id = %s", (job_id,))
    for table, key in [
        ("analysis_jobs", job_id),
        ("bid_attachments", attachment_id),
        ("bid_notices", notice_id),
    ]:
        admin_conn.execute(f"DELETE FROM {table} WHERE id = %s", (key,))
    admin_conn.commit()


def test_worker_can_write_analysis_tables(ids, worker_conn):
    worker_conn.execute(text("SELECT id FROM analysis_jobs WHERE id = :job FOR UPDATE"), ids)
    updated = worker_conn.execute(
        text(
            "UPDATE analysis_jobs SET status = 'ANALYZING', started_at = now(), model = 'm',"
            " prompt_version = 'v', raw_response = 'r' WHERE id = :job"
        ),
        ids,
    )
    worker_conn.execute(
        text(
            "INSERT INTO document_analyses"
            " (analysis_job_id, bid_attachment_id, status, error_message, created_at)"
            " VALUES (:job, :attachment, 'FAILED', '테스트', now())"
        ),
        ids,
    )
    worker_conn.execute(
        text(
            "INSERT INTO bid_analyses"
            " (bid_notice_id, analysis_job_id, report, analyzed_at, created_at, updated_at)"
            " VALUES (:notice, :job, '{}', now(), now(), now())"
        ),
        ids,
    )
    replaced = worker_conn.execute(
        text("UPDATE bid_analyses SET report = '[]' WHERE bid_notice_id = :notice"), ids
    )

    assert updated.rowcount == 1
    assert replaced.rowcount == 1


def test_worker_can_read_analysis_targets(ids, admin_conn, worker_conn):
    admin_conn.execute(
        "INSERT INTO analysis_job_attachments (analysis_job_id, bid_attachment_id, priority, created_at)"
        " VALUES (%s, %s, 1, now())",
        (ids["job"], ids["attachment"]),
    )
    admin_conn.commit()

    row = worker_conn.execute(
        text("SELECT bid_attachment_id, priority FROM analysis_job_attachments WHERE analysis_job_id = :job"),
        ids,
    ).one()

    assert tuple(row) == (ids["attachment"], 1)


def test_worker_can_read_notice_and_attachment(ids, worker_conn):
    row = worker_conn.execute(
        text(
            "SELECT n.title, a.file_name FROM bid_notices n"
            " JOIN bid_attachments a ON a.bid_notice_id = n.id WHERE n.id = :notice"
        ),
        ids,
    ).one()

    assert tuple(row) == ("테스트 공고", "제안요청서.pdf")


@pytest.mark.parametrize(
    "sql",
    [
        "UPDATE bid_notices SET title = '변경'",
        "DELETE FROM bid_notices",
        "UPDATE bid_attachments SET is_analyzed = TRUE",
        "UPDATE bid_match_results SET total_score = 100",
        "INSERT INTO analysis_jobs (bid_notice_id, status, created_at, updated_at)"
        " VALUES (1, 'PENDING', now(), now())",
        "UPDATE analysis_jobs SET bid_notice_id = 1",
        "DELETE FROM document_analyses",
        "INSERT INTO analysis_job_attachments (analysis_job_id, bid_attachment_id, priority, created_at)"
        " VALUES (1, 1, 1, now())",
        "UPDATE analysis_job_attachments SET priority = 2",
        "SELECT password_hash FROM users",
        "SELECT company_name FROM companies",
        "CREATE TABLE worker_table (id INT)",
        "ALTER TABLE analysis_jobs ADD COLUMN extra INT",
        "DROP TABLE document_analyses",
    ],
)
def test_worker_is_denied_outside_allowed_scope(worker_conn, sql):
    with pytest.raises(ProgrammingError, match="permission denied|must be owner"):
        worker_conn.execute(text(sql))
