# Logging Rule

로깅 설정, Request ID, 로그를 남기는 위치와 레벨을 정한다.

---

## 1. 로깅 설정

**로깅은 `app/logging_config.py`의 `setup_logging(level)`에서 `dictConfig`로 한 번 설정한다.** `main.py`가 앱을 만들기 전에 호출한다.

```python
def setup_logging(level: str) -> None:
    logging.config.dictConfig({
        "version": 1,
        "disable_existing_loggers": False,   # uvicorn 등 이미 만들어진 로거를 끄지 않음
        "filters": {"request_id": {"()": RequestIdFilter}},
        "formatters": {"default": {
            "format": "%(asctime)s.%(msecs)03d %(levelname)5s %(process)d --- "
                      "%(name)-25s [%(request_id)s] : %(message)s",
            "datefmt": "%Y-%m-%d %H:%M:%S",
        }},
        "handlers": {"console": {"class": "logging.StreamHandler", "formatter": "default", "filters": ["request_id"]}},
        "root": {"level": level, "handlers": ["console"]},
    })
```

- 로그 레벨은 설정값(`log_level`)으로 바꾼다.
- 모듈마다 `logger = logging.getLogger(__name__)`을 쓴다. `print`는 쓰지 않는다.
- 메시지는 f-string이 아니라 `%s` 인자로 넘긴다. 예: `logger.info("삭제 %d건", deleted)`

---

## 2. Request ID

**요청마다 ID를 정해 그 요청의 모든 앱 로그와 응답 헤더 `X-Request-ID`에 남긴다.**

- 들어온 `X-Request-ID` 헤더가 `[A-Za-z0-9-]{1,64}` 형식이면 그 값을 쓰고, 아니면 `uuid4().hex`로 만든다. 형식이 맞지 않는 값을 그대로 로그에 넣지 않는다.
- 앞단 프록시(Nginx 등)가 ID를 넘겨주면 프록시 로그와 앱 로그를 같은 ID로 연결할 수 있다.

```python
# logging_config.py: 요청마다 따로 복사되는 컨텍스트에 저장. 요청 밖의 로그는 "-"
request_id_var: ContextVar[str] = ContextVar("request_id", default="-")

class RequestIdFilter(logging.Filter):
    def filter(self, record: logging.LogRecord) -> bool:
        record.request_id = request_id_var.get()
        return True

# middleware.py
async def request_id(request: Request, call_next) -> Response:
    incoming = request.headers.get(REQUEST_ID_HEADER, "")
    rid = incoming if _VALID_REQUEST_ID.fullmatch(incoming) else uuid.uuid4().hex
    request_id_var.set(rid)
    response = await call_next(request)
    response.headers[REQUEST_ID_HEADER] = rid
    return response
```

- **요청이 끝나도 ContextVar 값을 지우지 않는다.** 요청마다 복사된 컨텍스트라 다른 요청으로 새지 않는다(동시 요청 20건으로 확인). 지우면 미들웨어 바깥에서 찍히는 500 스택 트레이스에 ID가 빠진다.
- `def` 엔드포인트(스레드풀)에도 컨텍스트가 복사되어 ID가 찍힌다.
- **미처리 예외의 500 응답은 미들웨어 바깥에서 만들어진다.** 그래서 500 핸들러에서 응답 헤더에 ID를 직접 붙인다.

---

## 3. 접근 로그는 남기지 않는다

**메서드, 경로, 상태 코드, 응답 시간 같은 접근 로그는 앱에서 남기지 않는다.** 앞단 프록시의 접근 로그와 중복된다. 앱은 프록시가 모르는 정보(업무 예외, 스택 트레이스)를 Request ID로 묶어서 남긴다.

---

## 4. 레벨과 위치

| 상황 | 레벨 | 위치 |
|---|---|---|
| 업무 예외 (`ApiException`) | `warning` + 메시지 | 예외 핸들러 |
| 검증 실패 (422) | `warning` + 오류 위치와 메시지 | 예외 핸들러 |
| 미처리 예외 (500) | `logger.exception` (스택 트레이스 포함) | 예외 핸들러 |
| 자원 생성과 정리 (엔진, 스케줄러 잡 등록과 다음 실행 시각) | `info` | lifespan, `scheduler.py` |
| 스케줄러 잡 결과 (처리 건수 등) | `info` | 잡 함수 |

- 예외 로그는 핸들러에서 한 번만 남긴다. service나 router에서 잡아서 로그를 남기고 다시 던지지 않는다.
- 정상 요청 흐름에는 로그를 남기지 않는다.

---

## 5. 민감정보

- DB 접속 URL은 비밀번호를 가려서 남긴다. 예: `url.render_as_string(hide_password=True)`
