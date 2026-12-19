import atexit
import os
import re
import shutil
import tempfile
from collections.abc import Iterator
from pathlib import Path

import psycopg
import pytest
from fastapi.testclient import TestClient
from testcontainers.community.postgres import PostgresContainer

_MIGRATION_DIR = Path(__file__).parents[2] / "backend/src/main/resources/db/migration"
_WORKER_USER = "bidradar_ai_worker"
_WORKER_PASSWORD = "test-worker'password"
_DB_NAME = "bidradar_test"


def _apply_migrations(admin_dsn: str) -> None:
    """Spring Boot의 Flyway SQL을 버전 순으로 실행한다. 스키마 정의를 한 벌로 유지하기 위함이다."""
    files = sorted(_MIGRATION_DIR.glob("V*.sql"), key=lambda p: int(re.match(r"V(\d+)__", p.name)[1]))
    assert files, f"마이그레이션 파일이 없습니다: {_MIGRATION_DIR}"
    with psycopg.connect(admin_dsn) as conn:
        for file in files:
            sql = file.read_text(encoding="utf-8").replace("${aiWorkerDbPassword}", _WORKER_PASSWORD)
            conn.execute(sql)


# app.main이 import 시점에 설정을 읽으므로, 그 전에 DB를 띄우고 환경변수로 .env 값을 덮어쓴다.
_postgres = PostgresContainer("postgres:16", dbname=_DB_NAME, driver=None).start()
atexit.register(_postgres.stop)
_ADMIN_DSN = _postgres.get_connection_url()
_apply_migrations(_ADMIN_DSN)
_STORAGE_ROOT = tempfile.mkdtemp(prefix="bidradar-attachments-")
atexit.register(shutil.rmtree, _STORAGE_ROOT, ignore_errors=True)

os.environ.update(
    LOG_LEVEL="INFO",
    DB_HOST=_postgres.get_container_host_ip(),
    DB_PORT=str(_postgres.get_exposed_port(5432)),
    DB_NAME=_DB_NAME,
    DB_USER=_WORKER_USER,
    DB_PASSWORD=_WORKER_PASSWORD,
    ATTACHMENT_STORAGE_ROOT=_STORAGE_ROOT,
    MAX_DOCUMENT_CHARS="80000",
    # 테스트는 가짜 Claude로 바꿔 끼우므로 실제 키를 쓰지 않는다
    ANTHROPIC_API_KEY="test-key",
    ANTHROPIC_MODEL="claude-opus-5-5",
    ANTHROPIC_INPUT_USD_PER_MTOK="4",
    ANTHROPIC_OUTPUT_USD_PER_MTOK="20",
)

from app.main import app  # noqa: E402


@pytest.fixture
def client() -> Iterator[TestClient]:
    with TestClient(app, raise_server_exceptions=False) as c:
        assert app.state.engine.url.database == _DB_NAME
        yield c


@pytest.fixture
def admin_conn() -> Iterator[psycopg.Connection]:
    """Spring Boot 쪽 데이터를 준비하는 관리자 연결. 테스트가 끝나면 되돌린다."""
    # 잠금이 겹치면 멈추지 않고 실패하게 한다
    with psycopg.connect(_ADMIN_DSN, options="-c lock_timeout=5s") as conn:
        yield conn
        conn.rollback()
