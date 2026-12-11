# Response Rule

공통 응답 포맷과 예외 처리를 정한다. 둘 다 `ResultCode`를 기준으로 동작하므로 한 문서에서 다룬다.

---

## 1. 공통 응답 포맷

**성공과 실패 모두 `{header: {resultCode, resultMessage}, data}` 포맷으로 래핑한다.**

```json
{ "header": { "resultCode": "200", "resultMessage": "성공" }, "data": { ... } }
```

- FastAPI 관례는 성공 응답을 래핑하지 않는다. 그래도 래핑하는 이유는 프론트엔드와 같은 제품의 다른 백엔드(Spring)가 이미 이 포맷을 쓰기 때문이다. 대신 반환 타입마다 `ApiResponse[...]`를 쓰고 Swagger 스키마가 늘어나는 것을 감수한다.
- 응답 클래스 이름은 `fastapi.Response`와 겹치지 않게 `ApiResponse`로 한다.
- 위치는 `app/schemas.py`다.

```python
class ApiResponse[T](BaseSchema):
    header: Header
    data: T | None = None

    @classmethod
    def success(cls, data: T | None = None) -> "ApiResponse[T]":
        return cls(header=Header.of(ResultCode.SUCCESS), data=data)

    @classmethod
    def fail(cls, result_code: ResultCode, data: T | None = None) -> "ApiResponse[T]":
        return cls(header=Header.of(result_code), data=data)
```

---

## 2. `ResultCode`

**`ResultCode`는 `(HTTP 상태 문자열, 메시지)`를 값으로 갖는 Enum이다.**

```python
class ResultCode(Enum):
    SUCCESS = ("200", "성공")
    VALIDATION_ERROR = ("422", "입력한 값이 유효하지 않습니다.")
    UNAUTHORIZED = ("401", "인증이 필요합니다.")
    FORBIDDEN = ("403", "권한이 없습니다.")
    ITEM_NOT_FOUND = ("404", "항목을 찾을 수 없습니다.")
    DUPLICATE_EMAIL = ("409", "이미 가입된 이메일입니다.")
    INTERNAL_ERROR = ("500", "서버 오류가 발생했습니다.")

    def __init__(self, code: str, message: str):
        self.code = code
        self.message = message
```

- `resultCode`는 HTTP 상태와 **항상 같다**. 응답의 HTTP 상태는 `int(result_code.code)`로 만든다.
- 같은 HTTP 상태라도 상황마다 메시지가 다르면 항목을 따로 추가한다. 예: `DUPLICATE_EMAIL`, `DUPLICATE_ITEM_CODE`
- 쓰지 않는 항목은 지운다. 없는 경로의 404는 `StarletteHTTPException` 핸들러가 처리하므로 범용 `NOT_FOUND`는 필요 없다.

---

## 3. 성공 응답

- **성공은 모두 HTTP 200 + `resultCode "200"`이다.** 생성 API도 201을 쓰지 않는다. HTTP 상태와 `resultCode`를 항상 일치시키고 `SUCCESS` 하나로 충분하게 하기 위해서다.
- 돌려줄 값이 없으면 `ApiResponse[None]`이다. 등록 API도 생성된 객체를 다시 조회해서 돌려주지 않는다.
- **응답 모델은 반환 타입 힌트로만 지정한다.** 데코레이터에 `response_model`을 또 쓰지 않는다(ruff `FAST001`). `response_model`은 반환 타입과 응답 스키마를 다르게 해야 할 때만 쓴다. ruff는 `ApiResponse[None]`처럼 `None`이 들어간 타입은 검사하지 않으므로 직접 지킨다.

```python
@router.post("")
def create_item(body: ItemCreateRequest, db: Annotated[Session, Depends(get_db)]) -> ApiResponse[None]:
    service.create_item(db, body)
    return ApiResponse.success()
```

---

## 4. 업무 예외: `ApiException`

**업무 실패는 service에서 `ApiException(ResultCode)`를 던진다.** router나 service가 실패 응답을 직접 만들지 않는다.

```python
class ApiException(Exception):
    def __init__(self, result_code: ResultCode):
        super().__init__(result_code.message)
        self.result_code = result_code
```

- 예외는 실패의 의미만 담는다. 응답은 핸들러가 만든다.
- FastAPI의 `HTTPException`을 업무 실패에 쓰지 않는다. `ResultCode`로 메시지를 관리하지 못하기 때문이다.
- 의존 방향은 `exceptions.py → schemas.py` 한쪽만이다. `ResultCode`는 `schemas.py`에 둔다(순환 import 방지).

**중복 검사는 사전 조회로 한다.** 있으면 `ApiException(ResultCode.DUPLICATE_...)`를 던진다. 동시 요청이 겹치는 드문 경우는 DB의 UNIQUE 제약이 막고 500이 된다(데이터는 안전하다). `IntegrityError`를 잡아서 DB 에러 코드와 제약 이름으로 변환하는 방식은 코드가 지저분해서 쓰지 않는다.

---

## 5. 예외 핸들러

**핸들러 4개를 `exceptions.py`에 두고 `main.py`에서 등록한다.**

| 예외 | 응답 | 로그 |
|---|---|---|
| `ApiException` | `result_code` 그대로 | `warning` |
| `RequestValidationError` | 422 `VALIDATION_ERROR`, `data`에 오류 위치와 메시지 | `warning` |
| `StarletteHTTPException` | 원래 상태 코드와 `detail` (없는 경로 404, 허용되지 않은 메서드 405) | 없음 |
| `Exception` (미처리) | 500 `INTERNAL_ERROR` | `logger.exception` (스택 트레이스) |

- 핸들러는 `JSONResponse`를 직접 만들므로 `model_dump(mode="json")`이 필요하다.
- `StarletteHTTPException` 핸들러는 FastAPI 기본 포맷(`{"detail": ...}`)을 공통 포맷으로 맞추는 용도다. FastAPI의 `HTTPException`이 아니라 Starlette 것을 등록해야 라우팅 단계의 404와 405도 잡힌다.
- 검증 실패의 `data`는 `exc.errors()`의 `loc`(전체 경로)와 `msg`를 이어 붙인 문자열이다. 예: `body.password: String should have at least 8 characters`. 어느 필드가 문제인지 로그에도 같은 내용을 남긴다.
- 500 응답의 `data`에 예외 메시지, 스택 트레이스, SQL을 넣지 않는다.

```python
async def validation_exception_handler(request: Request, exc: RequestValidationError) -> JSONResponse:
    detail = ", ".join(f"{'.'.join(str(p) for p in err['loc'])}: {err['msg']}" for err in exc.errors())
    logger.warning("ValidationException: %s", detail)
    return _fail(ResultCode.VALIDATION_ERROR, detail)
```
