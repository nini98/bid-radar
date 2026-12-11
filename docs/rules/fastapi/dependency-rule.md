# Dependency Rule

`Depends`로 무엇을 주입하고, 어디에 선언하는지 정한다.

---

## 1. 의존성에 두는 것

**의존성은 요청 준비(DB 세션), 인증, 권한만 맡는다.** 업무 규칙(404, 409)은 service가 판단한다(`structure-rule.md`).

- 의존성 인자는 `Annotated[타입, Depends(함수)]`로 쓴다.
- service는 모듈 함수로 직접 호출한다. service나 crud를 `Depends`로 주입하지 않는다.

---

## 2. yield 의존성: `get_db`

**DB 세션은 yield 의존성 `get_db`로 요청마다 빌려준다.** 엔진은 lifespan이 만든 `app.state.engine`을 쓴다.

```python
def get_db(request: Request) -> Iterator[Session]:
    engine: Engine = request.app.state.engine
    with Session(engine) as session:
        yield session
```

- 이름은 `get_db`, 인자 이름은 `db`다. `get_session`이나 `session`은 로그인 세션과 헷갈려서 쓰지 않는다.
- **`get_db`에서 commit하지 않는다.** `yield` 뒤의 코드는 기본 scope(`"request"`)에서 응답을 보낸 뒤에 실행된다. 여기서 commit이 실패하면 클라이언트는 이미 200을 받았는데 저장은 안 된 상태가 된다. commit 위치는 `database-rule.md` 5절을 따른다.
- 한 요청 안에서는 같은 세션이 공유된다. 인증 의존성과 엔드포인트가 각각 `get_db`를 선언해도 세션은 하나다.

---

## 3. 로그인 확인은 라우터 묶음에서 한 번

**도메인 라우터를 `app/router.py`에서 공개 / 로그인 필요로 묶고, 로그인 필요 묶음에 인증 의존성을 건다.**

```python
public_router = APIRouter()
public_router.include_router(auth_router)

protected_router = APIRouter(dependencies=[Depends(get_current_user)])
protected_router.include_router(item_router)
```

- 사용자 값이 필요한 API만 `current_user` 인자를 따로 받는다. 같은 의존성은 한 요청에서 한 번만 실행되므로(캐시) 두 번 조회하지 않는다.
- 제외한 방식
  - API마다 `Depends`: 반복되고, 빠뜨리면 그 API가 공개된다.
  - `main.py`에서 라우터마다 `include_router(dependencies=...)`: 도메인이 늘수록 `main.py`가 커진다.
  - 미들웨어에서 URL 검사: 미들웨어에서 DB를 호출하지 않는다는 규칙과 충돌한다.
- **라우터를 `public_router`에 잘못 넣으면 그대로 공개된다.** 그래서 비로그인 401 테스트로 막는다(`testing-rule.md`).

---

## 4. 인증 의존성: `get_current_user`

**인증 의존성은 사용자를 응답 모델로 변환해서 반환한다.** service를 거치지 않으므로 변환도 여기서 한다.

```python
def get_current_user(
    db: Annotated[Session, Depends(get_db)],
    session_id: Annotated[str | None, Cookie(alias=SESSION_COOKIE_NAME)] = None,
) -> UserResponse:
    if not session_id:
        raise ApiException(ResultCode.UNAUTHORIZED)
    user = crud.select_session_user_by_session_id(db, session_id)
    if user is None:
        raise ApiException(ResultCode.UNAUTHORIZED)
    return UserResponse.model_validate(user)
```

- **쿠키나 헤더는 `str | None = None`으로 받고 직접 401을 던진다.** 필수로 선언하면 값이 없을 때 401이 아니라 422가 된다.
- 쿠키 없음, 세션 없음, 만료를 구분하지 않고 `UNAUTHORIZED` 하나로 응답한다. 클라이언트가 할 일이 같고, 세션 ID가 유효한지 노출하지 않는다.
- 사용자 조회는 요청당 쿼리 한 번으로 한다. 예: 세션 테이블과 사용자 테이블을 JOIN

---

## 5. 권한 의존성: `require_role()` 팩토리

**권한 검사는 인자를 받아 의존성 함수를 반환하는 팩토리로 만든다.** 안쪽 함수는 `get_current_user`에 의존한다.

```python
def require_role(role: Literal["USER", "ADMIN"]) -> Callable[[UserResponse], None]:
    def check_role(current_user: Annotated[UserResponse, Depends(get_current_user)]) -> None:
        if current_user.role != role:
            raise ApiException(ResultCode.FORBIDDEN)
    return check_role

@router.delete("/{item_id}", dependencies=[Depends(require_role("ADMIN"))])
def delete_item(...): ...
```

- 공통 조건(로그인)은 라우터 묶음에, 예외 조건(특정 역할)은 API 데코레이터의 `dependencies=[...]`에 건다.
- 반환값이 필요 없는 의존성은 인자가 아니라 `dependencies=[...]`에 둔다.
- 제외한 방식: 역할 전용 라우터 묶음. API 하나 때문에 도메인 라우터를 나눠야 한다.

---

## 6. 요청 밖에서는 의존성을 쓰지 않는다

스케줄러 잡과 스크립트에는 요청이 없으므로 `get_db`를 쓸 수 없다. 엔진을 인자로 받아 `with Session(engine) as db:`로 직접 연다(`scheduler-rule.md`).
