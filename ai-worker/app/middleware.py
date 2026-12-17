import re
import uuid
from collections.abc import Awaitable, Callable

from fastapi import Request, Response

from app.logging_config import request_id_var

REQUEST_ID_HEADER = "X-Request-ID"
_VALID_REQUEST_ID = re.compile(r"[A-Za-z0-9-]{1,64}")


async def request_id(request: Request, call_next: Callable[[Request], Awaitable[Response]]) -> Response:
    incoming = request.headers.get(REQUEST_ID_HEADER, "")
    rid = incoming if _VALID_REQUEST_ID.fullmatch(incoming) else uuid.uuid4().hex
    request_id_var.set(rid)
    response = await call_next(request)
    response.headers[REQUEST_ID_HEADER] = rid
    return response
