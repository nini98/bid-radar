from functools import lru_cache
from typing import Literal

from pydantic import PositiveInt, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        hide_input_in_errors=True,  # 설정 오류 메시지에 비밀번호가 찍히지 않게 한다
    )

    log_level: Literal["DEBUG", "INFO", "WARNING", "ERROR"]

    db_host: str
    db_port: PositiveInt
    db_name: str
    db_user: str
    db_password: SecretStr

    max_document_chars: PositiveInt  # 문서 하나에서 분석할 최대 글자 수


@lru_cache
def get_settings() -> Settings:
    return Settings()
