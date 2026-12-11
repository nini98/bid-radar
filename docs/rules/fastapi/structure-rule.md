# Structure Rule

FastAPI 프로젝트의 디렉터리 구조, 파일별 책임, 의존 방향을 정한다.

---

## 1. 디렉터리 구조

**레이어 폴더(`controller/`, `service/`)가 아니라 도메인(기능) 단위 패키지로 나눈다.**

```
app/
├── main.py             # 앱 생성, lifespan, 라우터·미들웨어·예외 핸들러 등록
├── router.py           # 도메인 라우터를 공개 / 로그인 필요로 묶음
├── config.py           # Settings
├── database.py         # 엔진, get_db, 모델 공통 Base
├── schemas.py          # 공용 스키마 (BaseSchema, ApiResponse, ResultCode, UtcDatetime)
├── exceptions.py       # ApiException + 예외 핸들러
├── logging_config.py   # 로깅 설정
├── middleware.py       # 미들웨어
├── pagination.py       # PageRequest, PageResponse
├── scheduler.py        # 스케줄러 생성, 잡 등록
└── {domain}/
    ├── router.py       # 엔드포인트
    ├── schemas.py      # 요청/응답 모델
    ├── service.py      # 업무 규칙, 트랜잭션 경계
    ├── models.py       # ORM 모델
    ├── crud.py         # DB 접근
    ├── dependencies.py # 도메인 의존성 (필요할 때만)
    ├── constants.py    # 도메인 상수 (필요할 때만)
    └── jobs.py         # 스케줄러가 호출하는 잡 함수 (필요할 때만)
```

- 여러 도메인이 쓰는 것만 `app/` 바로 아래에 둔다. 한 도메인만 쓰면 그 도메인 폴더에 둔다.
- 파일 이름이 표준 라이브러리와 겹치지 않게 한다. 예: `logging.py`가 아니라 `logging_config.py`
- DB를 쓰지 않는 서비스는 `models.py`, `crud.py`, `database.py`를 두지 않는다.

---

## 2. 계층별 책임

| 파일 | 하는 일 | 하지 않는 일 |
|---|---|---|
| `router.py` | 요청 받기, 의존성 선언, service 호출, `ApiResponse` 래핑, 쿠키·헤더 같은 HTTP 처리 | 업무 판단, DB 접근, 모델 → DTO 변환 |
| `service.py` | 업무 규칙 검사(404, 409), 여러 crud 조합, `commit()`, 모델 → DTO 변환 | HTTP 객체(`Request`, `Response`, 쿠키) 다루기 |
| `crud.py` | 쿼리 실행, 모델 반환 | `commit()`, 업무 판단, 예외 결정 |
| `dependencies.py` | 요청 준비(DB 세션), 인증, 권한 | 업무 규칙(404, 409) 판단 |

- HTTP 관심사는 router, 업무는 service로 나눈다. 예: 로그인 service는 세션 ID만 반환하고, 쿠키는 router가 `Response.set_cookie()`로 붙인다.
- 업무 규칙 위반(없는 리소스 404, 중복 409)은 service가 판단한다. 존재 확인을 의존성으로 만들지 않는다. 그렇게 하면 404와 409를 내는 위치가 나뉘고, 요청 밖(스케줄러, 스크립트)에서는 검증되지 않는다.
- service는 클래스가 아니라 모듈 함수로 작성한다. DB 세션은 첫 번째 인자 `db`로 받는다.

```python
# router
@router.get("/{item_id}")
def get_item(item_id: int, db: Annotated[Session, Depends(get_db)]) -> ApiResponse[ItemResponse]:
    return ApiResponse.success(service.get_item(db, item_id))
```

---

## 3. 의존 방향

**도메인 안은 `router → service → crud → models` 한 방향이다. router가 crud를 직접 호출하지 않는다.**

정해 둔 예외는 두 가지다.

- 인증 의존성(`get_current_user`)은 service를 거치지 않고 crud를 직접 호출한다. 요청 준비 단계라 service의 유스케이스가 아니다.
- 스케줄러 잡(`jobs.py`)은 crud를 직접 호출하고 직접 commit한다. 자세한 내용은 `scheduler-rule.md`를 따른다.

그 밖의 규칙은 다음과 같다.

- 도메인 사이 의존은 한 방향만 둔다. 서로 import하면 순환 import가 생긴다.
- 공용 모듈 사이도 한 방향만 둔다. 예: `exceptions.py → schemas.py` (반대 방향 금지)
- 모듈 안에서만 쓰는 함수와 상수는 이름을 `_`로 시작한다. 예: `_get_item_or_404`, `_SORT_COLUMNS`

---

## 4. `main.py`와 `router.py`

**`main.py`는 등록만 하고 로직을 두지 않는다.** 앱 생성, lifespan, 라우터 두 개, 미들웨어, 예외 핸들러를 등록한다.

**lifespan에서 자원을 만들고 정리한다.** 엔진은 `app.state`에 둔다. 정리는 만든 순서의 반대로 한다.

```python
@asynccontextmanager
async def lifespan(app: FastAPI):
    app.state.engine = create_db_engine(settings)
    scheduler = None
    if settings.scheduler_enabled:
        scheduler = create_scheduler(app.state.engine, settings)
        scheduler.start()
    yield
    if scheduler is not None:
        scheduler.shutdown()      # 실행 중인 잡이 끝날 때까지 기다린 뒤
    app.state.engine.dispose()    # 엔진 정리
```

**도메인 라우터는 `app/router.py`에서 공개 / 로그인 필요로 묶는다.** `main.py`는 묶음 두 개만 등록한다. 이유는 `dependency-rule.md` 3절에 있다.

---

## 5. `def`와 `async def`

**엔드포인트와 의존성은 기본으로 `def`를 쓴다.**

- `def`는 스레드풀에서 실행되므로 블로킹 호출(동기 DB, `time.sleep`)이 있어도 다른 요청을 막지 않는다.
- **`async def` 안에서 블로킹 호출을 하지 않는다.** 블로킹 호출은 그 워커 프로세스의 이벤트 루프를 멈춰서, 같은 워커가 처리하는 다른 요청까지 전부 멈춘다.
- 미들웨어(`@app.middleware("http")`)는 구조상 `async`다. 그래서 미들웨어 안에서는 DB 호출을 하지 않는다.
- 동기 SQLAlchemy를 쓰면 DB를 쓰는 엔드포인트와 의존성은 모두 `def`로 통일한다.

확인한 동작:

| 엔드포인트 | 다른 요청이 막히는가 |
|---|---|
| `async def` + `time.sleep(5)` | 막힘 (같은 워커 전체) |
| `def` + `time.sleep(5)` | 안 막힘 (스레드풀) |
| `async def` + `await asyncio.sleep(5)` | 안 막힘 |
