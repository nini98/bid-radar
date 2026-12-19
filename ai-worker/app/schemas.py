from enum import Enum

from pydantic import BaseModel, ConfigDict
from pydantic.alias_generators import to_camel


class BaseSchema(BaseModel):
    model_config = ConfigDict(
        alias_generator=to_camel,
        validate_by_name=True,
        serialize_by_alias=True,
        from_attributes=True,
    )


class ResultCode(Enum):
    SUCCESS = ("200", "성공")
    VALIDATION_ERROR = ("422", "입력한 값이 유효하지 않습니다.")
    ANALYSIS_JOB_NOT_FOUND = ("404", "분석 작업을 찾을 수 없습니다.")
    ANALYSIS_JOB_NOT_PENDING = ("409", "대기 중인 분석 작업이 아닙니다.")
    INTERNAL_ERROR = ("500", "서버 오류가 발생했습니다.")
    DATABASE_UNAVAILABLE = ("503", "DB에 연결할 수 없습니다.")

    def __init__(self, code: str, message: str):
        self.code = code
        self.message = message


class Header(BaseSchema):
    result_code: str
    result_message: str

    @classmethod
    def of(cls, result_code: ResultCode) -> "Header":
        return cls(result_code=result_code.code, result_message=result_code.message)


class ApiResponse[T](BaseSchema):
    header: Header
    data: T | None = None

    @classmethod
    def success(cls, data: T | None = None) -> "ApiResponse[T]":
        return cls(header=Header.of(ResultCode.SUCCESS), data=data)

    @classmethod
    def fail(cls, result_code: ResultCode, data: T | None = None) -> "ApiResponse[T]":
        return cls(header=Header.of(result_code), data=data)
