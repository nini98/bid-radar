# Database Rule

SQLAlchemy 2.0 ORM(동기)으로 DB에 접근하는 규칙이다. 엔진, 모델, crud, 트랜잭션을 다룬다.
DB에 접근하지 않는 서비스에는 적용하지 않는다.

---

## 1. 사용 범위

**SQLAlchemy 2.0 스타일 ORM만 쓴다.**

- 쓰는 것: `DeclarativeBase`, `Mapped[...]` / `mapped_column()`, `Session`, `select()`, `relationship()`
- 쓰지 않는 것: `session.query()`와 `Column(...)` 선언(1.x 스타일), `Base.metadata.create_all()`(스키마는 SQL 파일로 관리), `AsyncSession`
- 검색하면 1.x 예제가 섞여 나온다. 공식 문서의 2.0 ORM 섹션을 기준으로 한다.
- SQLModel은 쓰지 않는다. 엔티티와 DTO를 한 클래스 체계로 쓰는 방식이라 스키마를 따로 두는 구조와 맞지 않는다.

---

## 2. 엔진

**엔진은 lifespan에서 만들어 `app.state.engine`에 두고, 종료 시 `dispose()`한다.**

```python
def create_db_engine(settings: Settings) -> Engine:
    url = URL.create(drivername=..., username=settings.db_user, password=settings.db_user_password, ...)
    engine = create_engine(url, pool_size=5, max_overflow=10, pool_pre_ping=True, pool_recycle=3600)
    logger.info("DB engine created: %s", url.render_as_string(hide_password=True))
    return engine
```

- 접속 URL은 문자열 조립이 아니라 `URL.create()`로 만든다. 비밀번호에 특수문자가 있어도 깨지지 않는다.
- 앱은 DML 권한(`SELECT, INSERT, UPDATE, DELETE`)만 가진 계정으로 접속한다. DDL은 스키마 SQL을 실행하는 관리자 계정만 한다.

---

## 3. 모델

**모델은 도메인별 `models.py`에 두고, 공통 `Base`(`app/database.py`)를 상속한다.**

```python
class Item(Base):
    __tablename__ = "items"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    code: Mapped[str] = mapped_column(String(30))
    created_by: Mapped[int] = mapped_column(ForeignKey("users.id"))
    created_at: Mapped[datetime] = mapped_column(server_default=func.now())

    # 지연 로딩 금지: 필요한 조회에서 joinedload로 가져온다 (빠뜨리면 에러)
    creator: Mapped[User] = relationship(lazy="raise")
```

- **스키마의 기준은 SQL 파일이고, 모델은 거기에 맞춘다.** UNIQUE, CHECK, 인덱스는 모델에 적지 않는다(중복).
- DB 기본값이 있는 컬럼은 `server_default`를 적는다. 적지 않으면 INSERT에 NULL이 들어간다.
- 모델 이름이 SQLAlchemy 이름과 겹치지 않게 한다. 예: `sessions` 테이블 모델은 `Session`이 아니라 `UserSession`
- **시각 컬럼은 `DATETIME`에 UTC로 저장한다.** 표시 시간대 변환은 클라이언트가 한다(`schema-rule.md` 6절).
- **연관관계는 `relationship(lazy="raise")`로 둔다.** 필요한 조회에서 `joinedload`로 명시적으로 가져온다. 빠뜨리면 에러가 나서 N+1을 바로 알 수 있다.

---

## 4. crud

**crud는 쿼리를 실행하고 ORM 모델을 반환한다. commit하지 않는다.**

### 이름

- `select_` / `insert_` / `update_` / `delete_` / `exists_` + 대상 + `_by_조건`
- 예: `select_user_by_email`, `exists_item_by_code`, `delete_sessions_by_user_id`, `delete_items_created_before`

### 인자

- 요청 값을 거의 그대로 저장하면 **요청 DTO를 그대로 넘긴다.** 바인딩은 `model_dump(by_alias=False)`로 필드를 다시 나열하지 않는다.
- service가 값을 가공하면(`password_hash`, `role`) 개별 인자로 넘긴다.

```python
def insert_item(db: Session, data: ItemCreateRequest, created_by: int) -> None:
    db.add(Item(**data.model_dump(by_alias=False), created_by=created_by))
```

- 주의: DTO에만 있고 모델에 없는 필드는 에러 없이 무시된다. 저장 값은 테스트로 확인한다.

### 작업별 방식

| 작업 | 방식 |
|---|---|
| 한 건 조회 | `db.scalar(select(Model).where(...))` |
| 한 건 등록 | `db.add(Model(...))` |
| 한 건 수정 | 조회한 엔티티의 값을 바꾸고 service가 commit (**변경 감지**, 바뀐 컬럼만 UPDATE) |
| 한 건 삭제 | 조회한 엔티티를 `db.delete(entity)` |
| 검색, 정렬, 페이징, 집계, JOIN | `select()` 문으로 조립 |
| 여러 행 수정/삭제 | `update()` / `delete()` 문 한 번. 결과 건수는 `rowcount` |

- 한 건 수정에 `update()` 문을 쓰지 않는다. 404 확인용 조회가 따로 필요하고, 이미 조회한 엔티티에 반영되지 않는다.
- 수정 대입은 `model_dump(by_alias=False)` + `setattr` 반복으로 한다.

```python
def update_item(item: Item, data: ItemUpdateRequest) -> None:
    for field, value in data.model_dump(by_alias=False).items():
        setattr(item, field, value)
```

- **404 확인은 service의 `_get_..._or_404()`가 맡는다.** crud는 `None`을 반환할 뿐 예외를 결정하지 않는다.

### 동적 검색 조건

**조건 목록을 만드는 `_search_conditions()`를 두고 `.where(*conditions)`로 펼친다.** 값이 있을 때만 조건을 추가한다.

```python
def _search_conditions(params: ItemSearchRequest) -> list[ColumnElement[bool]]:
    conditions = []
    if params.category is not None:
        conditions.append(Item.category == params.category)
    if params.created_from is not None:
        conditions.append(Item.created_at >= params.created_from)
    if params.code:
        conditions.append(Item.code.startswith(params.code, autoescape=True))
    return conditions
```

- SQLAlchemy `.where()`는 `None`을 무시하지 않는다. 그래서 조건별 함수가 `None`을 반환하는 방식은 쓰지 않는다.
- 앞부분 일치 검색은 `startswith(..., autoescape=True)`로 한다. 인덱스를 탈 수 있고, `%`와 `_`는 글자로 처리된다.
- 목록 조회(`select_items`)와 건수 조회(`count_items`)가 같은 `_search_conditions()`를 쓴다. COUNT는 별도 쿼리다.

### 정렬

**사용자 입력은 허용된 값 → 모델 컬럼 매핑의 키로만 쓴다.** 입력 문자열을 SQL에 넣지 않는다.

```python
_SORT_COLUMNS = {"createdAt": Item.created_at, "code": Item.code}

order_by = sort_column.asc() if params.order == "asc" else sort_column.desc()
stmt = select(Item).where(*_search_conditions(params)).order_by(order_by, Item.id.desc())
```

- **두 번째 정렬로 `id desc`를 항상 붙인다.** 정렬 값이 같은 행이 있어도 페이지 경계가 흔들리지 않는다.

---

## 5. 트랜잭션

**commit은 service에서만, 함수 끝에서 한 번 한다.**

```python
def login(db: Session, data: LoginRequest) -> str:
    ...
    crud.delete_sessions_by_user_id(db, user.id)   # 1
    crud.insert_session(db, session_id, user.id)   # 2
    db.commit()                                    # 1과 2가 하나의 트랜잭션
    return session_id
```

- 세션은 첫 쿼리에서 트랜잭션을 자동으로 시작한다(autobegin). commit 전에 예외가 나면 `get_db`의 `with Session(...)`이 닫히면서 rollback된다.
- crud가 commit하지 않으므로 여러 crud 호출을 한 트랜잭션으로 묶을 수 있다.
- 변경 감지도 commit해야 저장된다. `flush`는 SQL을 보내기만 하고 확정하지 않는다.
- `expire_on_commit`은 기본값(True)을 유지한다. 쓰기 API가 저장 후 객체를 응답하지 않으므로 추가 SELECT가 생기지 않는다.
- 이유: FastAPI에는 `@Transactional` 같은 표준이 없다. 공식 튜토리얼과 풀스택 템플릿 모두 의존성은 세션만 주고 `commit()`을 명시적으로 호출한다. 그 위치를 유스케이스 단위인 service로 정했다.
- 제외한 방식
  - `with db.begin()` 블록: 인증 의존성이 같은 세션으로 먼저 SELECT해서 트랜잭션이 이미 시작된 상태라 `InvalidRequestError`가 난다.
  - yield 의존성에서 자동 commit: 트랜잭션 경계가 service가 아니라 요청 단위가 되고, 기본 scope에서는 응답을 보낸 뒤에 commit된다(`dependency-rule.md` 2절).
  - `@transactional` 데코레이터 직접 구현
- 단점: `commit()`을 빠뜨리면 에러 없이 저장되지 않는다. 쓰기 API는 테스트에서 저장 여부까지 확인한다.

### 행 잠금 (`with_for_update()`)

**기본은 일반 SELECT다. 아래 세 조건을 모두 만족할 때만 잠금을 쓴다.**

1. 읽은 값으로 계산이나 판단을 하거나, 읽은 값을 그대로 저장한다. 예: 금액 계산, 재고나 잔액 차감, 한도 검사
2. 그 사이에 값이 바뀌면 정확해야 하는 데이터가 틀어진다.
3. 더 단순한 방법으로 막을 수 없다. 조건부 UPDATE 한 문장(`... WHERE qty >= :n`과 `rowcount` 확인)이나 UNIQUE 제약으로 해결되면 그쪽을 쓴다.

- 쓰지 않는 경우: 단순 조회, 요청 값으로 덮어쓰는 수정, 중복 확인(UNIQUE가 최종 방어선)
- 쓸 때: PK나 UNIQUE로 필요한 행만 잠근다. 여러 행은 항상 같은 순서로 잠근다(데드락 방지). 잠근 상태에서 외부 API를 호출하지 않는다. crud 함수 이름은 `select_..._for_update`로 한다.

---

## 6. 시각 계산

**짧은 만료(분 단위)처럼 정확해야 하는 시각 계산과 비교는 DB 시계로 한다.** 앱 서버와 DB 서버의 시계 차이에 영향받지 않는다.

```python
expires_at = func.timestampadd(text("MINUTE"), expire_minutes, func.utc_timestamp())
select(User).join(...).where(UserSession.expires_at > func.utc_timestamp())
```

- 세션 시간대 설정에 따라 값이 달라지는 함수(MySQL `NOW()` 등)가 아니라 UTC를 반환하는 함수를 쓴다.
- 일 단위처럼 수 초 차이가 영향 없는 계산은 앱 시계(`datetime.now(UTC)`)를 써도 된다. 대신 테스트에서 기준 시각을 주입할 수 있게 한다(`scheduler-rule.md`).
