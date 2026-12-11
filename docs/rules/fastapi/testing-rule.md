# Testing Rule

pytest와 `TestClient`로 테스트하는 규칙이다.

---

## 1. 범위: 통합 테스트 중심

**`TestClient` + 실제 테스트 DB로 API를 호출하는 통합 테스트를 기본으로 한다.**

- Spring의 슬라이스 테스트 같은 도구가 없고, 앱 기동 비용이 작아서 통합 테스트도 빠르다.
- 바꿔 끼울 수 있는 것은 `Depends()`로 주입한 것뿐이다. service와 crud는 모듈 함수로 직접 호출하므로 계층별 mock은 만들지 않는다.
- 스케줄러 잡은 스케줄러 없이 함수를 직접 호출한다.

**핵심 시나리오를 유형별로 하나씩 작성한다.**

- 대상: 성공 흐름, 검증 실패 422, 중복 409, 없는 리소스 404, 비로그인 401, 권한 없음 403, 트랜잭션 롤백, 잡
- 같은 경로를 타는 케이스는 반복하지 않는다. 예: 중복 409를 한 도메인에서 확인했으면 다른 도메인의 같은 패턴은 생략한다.
- **비로그인 401은 도메인 라우터마다 확인한다.** 라우터를 공개 묶음에 잘못 넣으면 그대로 공개되기 때문이다(`dependency-rule.md` 3절).
- 쓰기 API는 응답 코드만 보지 말고 조회해서 저장 값까지 확인한다. commit 누락과 DTO 필드 누락은 에러 없이 지나가기 때문이다.

---

## 2. 테스트 설정

**테스트 DB와 스케줄러 끄기는 `tests/conftest.py`에서 환경변수로 덮어쓴다.**

```python
import os

# app.main이 import 시점에 설정을 읽으므로, import 전에 환경변수로 .env 값을 덮어쓴다
os.environ["DB_NAME"] = "myapp_test"
os.environ["SCHEDULER_ENABLED"] = "false"

from app.main import app  # noqa: E402
```

- pydantic-settings는 환경변수가 `.env`보다 우선한다.
- import 순서가 중요하므로 아래쪽 import에 `# noqa: E402`를 붙인다.
- 테스트 DB는 개발 DB와 분리한다. 스키마는 개발 DB와 같은 SQL 파일로 만든다(정의는 한 벌).

---

## 3. 픽스처

**`client`(비로그인), `user_client`, `admin_client` 세 개를 둔다.**

```python
@pytest.fixture
def client() -> Iterator[TestClient]:
    with TestClient(app) as c:      # with 블록이어야 lifespan(엔진 생성/정리)이 실행된다
        assert app.state.engine.url.database == "myapp_test"   # 개발 DB 보호
        _clear_tables(app.state.engine)
        yield c

@pytest.fixture
def user_client(client: TestClient) -> TestClient:   # client: lifespan과 테이블 정리를 먼저 하기 위함
    return _logged_in_client(USER)
```

- **테이블은 테스트를 시작하기 전에 비운다.** 중간에 실패한 테스트가 남긴 데이터에 영향받지 않는다. FK 자식 테이블부터 `DELETE`한다.
- 테이블을 비우기 전에 테스트 DB인지 `assert`한다.
- **계정마다 `TestClient(app)`를 새로 만든다.** `TestClient` 하나는 쿠키를 하나만 들고 있어서, 같은 객체로 두 계정에 로그인하면 마지막 로그인이 덮어쓴다. 새 객체는 `with` 없이 만들어 lifespan을 다시 돌리지 않고 `client`가 만든 엔진을 같이 쓴다.
- **로그인 상태는 실제 가입 → 로그인으로 만든다.** 인증을 가짜로 넣지 않는다.
- 요청으로 만들 수 없는 상태는 DB에서 직접 바꾼다. 예: 가입 API는 `role`을 받지 않으므로 ADMIN은 가입 후 DB에서 `role`을 바꾼다. 세션 만료는 `expires_at`을 과거로 바꿔서 재현한다(시계를 조작하지 않음).

---

## 4. 바꿔 끼우기

### 의존성: `dependency_overrides`

**`Depends()`로 주입한 것은 `app.dependency_overrides`로 바꾼다. 넣을 때는 `monkeypatch.setitem`을 쓴다.**

```python
def test_delete_with_overridden_admin_user(client, user_client, monkeypatch):
    item_id = _create(user_client, ...)   # 등록은 실제 로그인 사용자로 (FK 때문에 가짜 사용자 불가)
    fake_admin = UserResponse(id=0, email="fake@example.com", name="가짜", role="ADMIN", created_at=...)
    monkeypatch.setitem(app.dependency_overrides, get_current_user, lambda: fake_admin)

    assert client.delete(f"{BASE}/{item_id}").status_code == 200
```

- `dependency_overrides`는 앱 전체가 공유하는 dict다. 직접 넣고 지우지 않으면 다음 테스트로 샌다. `monkeypatch`는 테스트가 끝나면 되돌린다.
- 의존성 하나를 바꾸면 그것을 쓰는 모든 곳에 반영된다. 예: `get_current_user`를 바꾸면 `require_role` 안쪽과 라우터 묶음의 로그인 확인까지 함께 바뀐다.
- 바꾼 값이 DB 데이터와 맞아야 하는지 확인한다. 예: 가짜 사용자 id로는 FK가 걸린 데이터를 등록할 수 없다.

### 모듈 함수: `monkeypatch`

**service가 호출하는 crud처럼 모듈 함수는 `monkeypatch.setattr`로 바꾼다.**

```python
def test_login_rolls_back_when_error_after_session_delete(user_client, monkeypatch):
    def fail(*args, **kwargs):
        raise RuntimeError("의도한 실패")
    monkeypatch.setattr(crud, "insert_session", fail)

    with pytest.raises(RuntimeError):
        user_client.post("/auth/login", json=...)

    assert user_client.get("/auth/me").status_code == 200   # 기존 세션 DELETE가 롤백됨
```

- **`TestClient`는 기본값(`raise_server_exceptions=True`)이면 서버의 미처리 예외를 테스트로 다시 던진다.** 500 응답이 아니라 `pytest.raises`로 받는다.

---

## 5. 시각

- **현재 시각에 따라 결과가 달라지는 함수는 기준 시각을 인자로 받게 만든다.** 테스트에서 그 값을 넣는다. 예: 잡의 `now` 인자(`scheduler-rule.md` 4절)
- DB 시계로 판단하는 로직은 DB 값을 과거로 바꿔서 재현한다.

---

## 6. 실행

```bash
uv run pytest
```

- 테스트 이름은 `test_{대상}_{조건}_{결과}` 형태로 무엇을 확인하는지 드러나게 쓴다. 예: `test_signup_duplicate_email_returns_409`
