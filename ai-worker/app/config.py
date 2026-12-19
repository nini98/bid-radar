from decimal import Decimal
from functools import lru_cache
from typing import Annotated, Literal

from pydantic import DirectoryPath, Field, PositiveInt, SecretStr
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

    # Spring Boot가 첨부파일을 저장하는 폴더. 백엔드와 같은 환경변수 이름을 쓴다.
    attachment_storage_root: DirectoryPath
    max_document_chars: PositiveInt  # 문서 하나에서 분석할 최대 글자 수

    anthropic_api_key: SecretStr
    anthropic_model: str
    # 모델을 바꾸면 단가도 함께 바꾼다. 분석 작업의 비용 기록에 쓴다.
    anthropic_input_usd_per_mtok: Annotated[Decimal, Field(gt=0)]
    anthropic_output_usd_per_mtok: Annotated[Decimal, Field(gt=0)]


@lru_cache
def get_settings() -> Settings:
    return Settings()
