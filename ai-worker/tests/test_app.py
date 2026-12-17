import pytest
from pydantic import ValidationError
from sqlalchemy import create_engine
from sqlalchemy.orm import Session

from app.config import Settings
from app.database import get_db
from app.health import service
from app.main import app


def test_health_database_up_returns_200(client):
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {"header": {"resultCode": "200", "resultMessage": "성공"}, "data": None}


def test_health_database_down_returns_503(client, monkeypatch):
    # 아무것도 듣지 않는 포트로 연결해 DB가 꺼진 상황을 만든다
    down_engine = create_engine("postgresql+psycopg://user:pw@127.0.0.1:1/none")

    def get_down_db():
        with Session(down_engine) as session:
            yield session

    monkeypatch.setitem(app.dependency_overrides, get_db, get_down_db)

    response = client.get("/health")

    assert response.status_code == 503
    assert response.json()["header"]["resultCode"] == "503"


def test_unhandled_exception_returns_500_without_detail(client, monkeypatch):
    def fail(db):
        raise RuntimeError("내부 상세 정보")

    monkeypatch.setattr(service, "check_database", fail)

    response = client.get("/health", headers={"X-Request-ID": "req-1"})

    assert response.status_code == 500
    assert response.json()["header"]["resultCode"] == "500"
    assert "내부 상세 정보" not in response.text
    assert response.headers["X-Request-ID"] == "req-1"


def test_unknown_path_returns_404_in_common_format(client):
    response = client.get("/unknown")

    assert response.status_code == 404
    assert response.json()["header"]["resultCode"] == "404"


def test_request_id_invalid_value_is_replaced(client):
    response = client.get("/health", headers={"X-Request-ID": "bad value!"})

    assert response.headers["X-Request-ID"] not in ("", "bad value!")


def test_settings_missing_value_reports_key_without_secrets(monkeypatch):
    monkeypatch.delenv("DB_HOST")
    monkeypatch.setenv("DB_PASSWORD", "do-not-print")

    with pytest.raises(ValidationError) as exc_info:
        Settings(_env_file=None)

    assert "db_host" in str(exc_info.value)
    assert "do-not-print" not in str(exc_info.value)
