import logging
from collections.abc import Iterator

from fastapi import Request
from sqlalchemy import URL, Engine, create_engine
from sqlalchemy.orm import DeclarativeBase, Session

from app.config import Settings

logger = logging.getLogger(__name__)

_CONNECT_TIMEOUT_SECONDS = 3


class Base(DeclarativeBase):
    """ORM 모델 공통 부모. 테이블은 Flyway가 만들고 모델은 매핑만 한다 (create_all 금지)."""


def create_db_engine(settings: Settings) -> Engine:
    url = URL.create(
        drivername="postgresql+psycopg",
        username=settings.db_user,
        password=settings.db_password.get_secret_value(),
        host=settings.db_host,
        port=settings.db_port,
        database=settings.db_name,
    )
    engine = create_engine(
        url,
        pool_size=5,
        max_overflow=10,
        pool_pre_ping=True,
        pool_recycle=3600,
        connect_args={"connect_timeout": _CONNECT_TIMEOUT_SECONDS},
    )
    logger.info("DB engine created: %s", url.render_as_string(hide_password=True))
    return engine


def get_db(request: Request) -> Iterator[Session]:
    engine: Engine = request.app.state.engine
    with Session(engine) as session:
        yield session
