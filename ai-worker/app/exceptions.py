import logging

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException

from app.logging_config import request_id_var
from app.middleware import REQUEST_ID_HEADER
from app.schemas import ApiResponse, Header, ResultCode

logger = logging.getLogger(__name__)


class ApiException(Exception):
    def __init__(self, result_code: ResultCode):
        super().__init__(result_code.message)
        self.result_code = result_code


def register_exception_handlers(app: FastAPI) -> None:
    app.add_exception_handler(ApiException, _api_exception_handler)
    app.add_exception_handler(RequestValidationError, _validation_exception_handler)
    app.add_exception_handler(StarletteHTTPException, _http_exception_handler)
    app.add_exception_handler(Exception, _unhandled_exception_handler)


async def _api_exception_handler(request: Request, exc: ApiException) -> JSONResponse:
    # 원인 예외가 있으면 함께 남긴다. 예: DB가 꺼진 것과 비밀번호가 틀린 것을 구분할 수 있다.
    if exc.__cause__ is None:
        logger.warning("ApiException: %s", exc)
    else:
        logger.warning("ApiException: %s (원인: %s)", exc, exc.__cause__)
    return _fail(exc.result_code)


async def _validation_exception_handler(request: Request, exc: RequestValidationError) -> JSONResponse:
    detail = ", ".join(f"{'.'.join(str(p) for p in err['loc'])}: {err['msg']}" for err in exc.errors())
    logger.warning("ValidationException: %s", detail)
    return _fail(ResultCode.VALIDATION_ERROR, detail)


async def _http_exception_handler(request: Request, exc: StarletteHTTPException) -> JSONResponse:
    header = Header(result_code=str(exc.status_code), result_message=str(exc.detail))
    return JSONResponse(
        status_code=exc.status_code,
        content=ApiResponse[None](header=header).model_dump(mode="json"),
        headers=exc.headers,
    )


async def _unhandled_exception_handler(request: Request, exc: Exception) -> JSONResponse:
    logger.error("UnhandledException", exc_info=exc)
    response = _fail(ResultCode.INTERNAL_ERROR)
    # 500 응답은 미들웨어 바깥에서 만들어지므로 여기서 직접 붙인다.
    response.headers[REQUEST_ID_HEADER] = request_id_var.get()
    return response


def _fail(result_code: ResultCode, data: str | None = None) -> JSONResponse:
    return JSONResponse(
        status_code=int(result_code.code),
        content=ApiResponse[str].fail(result_code, data).model_dump(mode="json"),
    )
