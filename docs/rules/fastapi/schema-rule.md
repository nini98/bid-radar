# Schema Rule

Pydantic 요청/응답 모델(스키마)의 작성 방식과 변환 규칙을 정한다.

---

## 1. `BaseSchema`

**모든 요청/응답 모델은 `app/schemas.py`의 `BaseSchema`를 상속한다.** 모델마다 `model_config`를 두지 않는다.

```python
class BaseSchema(BaseModel):
    model_config = ConfigDict(
        alias_generator=to_camel,   # JSON은 camelCase, Python은 snake_case
        validate_by_name=True,      # 코드 안에서는 snake_case 이름으로도 생성 가능
        serialize_by_alias=True,    # 응답은 camelCase로 직렬화
        from_attributes=True,       # ORM 모델 → 응답 모델 변환 (요청 JSON 검증에는 영향 없음)
    )
```

- 쿼리 파라미터도 camelCase다. 예: `?lineCode=L1&producedFrom=...`
- `model_dump()`는 alias(camelCase)로 나온다. 모델 필드나 ORM 인자에 넘길 때는 **`model_dump(by_alias=False)`**를 쓴다. 빠뜨리면 키가 맞지 않아 에러가 나므로 바로 드러난다.

---

## 2. 이름과 위치

- **요청은 `~Request`, 응답은 `~Response` 접미사**를 쓴다. 예: `SignupRequest`, `ItemCreateRequest`, `ItemUpdateRequest`, `ItemStatusUpdateRequest`, `ItemSearchRequest`, `ItemResponse`. FastAPI 템플릿의 `ItemCreate`, `ItemPublic` 스타일은 쓰지 않는다.
- 도메인 스키마는 `{domain}/schemas.py`, 여러 도메인이 쓰는 것은 `app/schemas.py`와 `app/pagination.py`에 둔다.

---

## 3. 요청 모델

**검증은 요청 모델에 모은다.** 제약은 `Annotated[타입, Field(...)]`로 쓴다.

```python
class ItemCreateRequest(BaseSchema):
    code: Annotated[str, Field(pattern=r"^ITEM-\d{4}$")]
    category: Literal["A", "B", "C"]
    qty: Annotated[int, Field(ge=0, le=1_000_000)]
    defect_qty: Annotated[int, Field(ge=0, le=1_000_000)]

    @model_validator(mode="after")
    def quantity_check(self) -> Self:
        if self.defect_qty > self.qty:
            raise ValueError("불량 수량은 전체 수량보다 클 수 없습니다")
        return self
```

- **허용값이 적고 거의 바뀌지 않으면 `Literal`**, 계속 늘어나는 값은 형식만 검증한다(`pattern`). DB 컬럼은 `VARCHAR`이고 허용값 검증은 Pydantic이 한다.
- 필드 사이 검증은 `@model_validator(mode="after")`로 한다. `ValueError`는 422가 된다.
- **사용자가 정하면 안 되는 값은 요청 모델에 두지 않는다**(Mass Assignment 방지). 예: 가입 요청에 `role`이 없고 service가 `"USER"`로 정한다. 등록자는 요청이 아니라 로그인 사용자에서 가져온다.
- 수정할 수 없는 값은 수정 요청 모델에 두지 않는다. 예: 문서나 라벨에 찍히는 업무 키(`code`)는 `UpdateRequest`에서 뺀다.
- **문자열 입력에는 최대 길이를 둔다.** 정책이 없는 필드도 입력 크기 제한으로 둔다(`security-rule.md`).

**수정은 `PUT`(전체 수정)과 `PATCH .../{action}`(특정 작업)으로 나눈다.** 범용 부분 수정(`exclude_unset`으로 들어온 필드만 바꾸기)은 쓰지 않는다.

- `PUT` 요청 모델은 수정 가능한 필드를 모두 필수로 둔다.
- 상태 변경처럼 별도 규칙이 있는 값은 전용 `PATCH` API와 요청 모델로 바꾼다. 예: `PATCH /items/{id}/status` + `ItemStatusUpdateRequest`

---

## 4. 쿼리 파라미터 모델

**검색 조건은 요청 모델 하나로 받는다.** `Annotated[Model, Query()]`로 선언한다.

```python
class ItemSearchRequest(PageRequest):
    sort: Literal["createdAt", "code"] = "createdAt"
    order: Literal["asc", "desc"] = "desc"
    category: Literal["A", "B", "C"] | None = None
    created_from: UtcDatetime | None = None
    created_to: UtcDatetime | None = None

    @model_validator(mode="after")
    def date_range_check(self) -> Self:
        if self.created_from and self.created_to and self.created_from > self.created_to:
            raise ValueError("조회 시작 시각은 종료 시각보다 늦을 수 없습니다")
        return self

@router.get("")
def search_items(params: Annotated[ItemSearchRequest, Query()], db: ...) -> ApiResponse[PageResponse[ItemResponse]]:
```

- 제외한 방식: 함수 인자로 나열(조건이 늘수록 길어지고 alias를 직접 지정해야 함), 클래스 두 개를 각각 `Query()`로 받기(정상 요청도 422), 각각 `Depends()`로 받기(날짜 역전이 422가 아니라 500)
- 정렬 허용값은 응답 필드명과 같은 camelCase로 한다.
- 기간 범위는 **`from <= 값 < to`**(끝 미포함)다. 하루를 조회하려면 `to`에 다음 날 0시를 넣는다.

---

## 5. 페이징 모델

**`PageRequest`는 상속하고, `PageResponse[T]`는 제네릭으로 감싼다.**

```python
class PageRequest(BaseSchema):
    page: Annotated[int, Field(ge=1)] = 1
    size: Annotated[int, Field(ge=1, le=100)] = 20

    @property
    def offset(self) -> int:              # 일반 property → 응답/OpenAPI에 나가지 않음
        return (self.page - 1) * self.size

class PageResponse[T](BaseSchema):
    items: list[T]
    total: int
    page: int
    size: int

    @computed_field                       # total/size로 계산해서 응답에 포함
    @property
    def total_pages(self) -> int:
        return math.ceil(self.total / self.size)

    @classmethod
    def of(cls, items: list[T], total: int, page_request: PageRequest) -> "PageResponse[T]": ...
```

- 응답 타입은 `ApiResponse[PageResponse[ItemResponse]]`다. `ItemPageResponse` 같은 하위 클래스는 만들지 않는다.
- 생성 헬퍼 이름은 `of()`로 맞춘다(`Header.of()`, `PageResponse.of()`).

---

## 6. 시각: `UtcDatetime`

**시각은 UTC로 저장하고, UTC(`...Z`)로 주고받는다. 표시할 시간대로 바꾸는 일은 클라이언트가 한다.**

```python
def _as_utc(v: datetime) -> datetime:
    return v.replace(tzinfo=UTC) if v.tzinfo is None else v.astimezone(UTC)

UtcDatetime = Annotated[datetime, AfterValidator(_as_utc)]
```

- 응답에서는 DB의 naive `DATETIME`에 UTC 표시를 붙여 `...Z`로 직렬화한다.
- 요청에서는 시간대 표시가 있으면 UTC로 변환하고, 없으면 UTC로 간주한다. 클라이언트가 UTC로 보낸다는 약속에 의존한다.
- `AwareDatetime`(시간대 표시 필수)은 검사만 하고 변환은 하지 않아 쓰지 않는다. 클라이언트 실수가 실제 문제가 되면 다시 검토한다.

---

## 7. 응답 모델과 변환

**ORM 모델 → 응답 모델 변환은 service에서 `Response.model_validate(model)`로 한다.**

```python
def get_item(db: Session, item_id: int) -> ItemResponse:
    return ItemResponse.model_validate(_get_item_or_404(db, item_id))
```

- crud는 ORM 모델을 반환한다. 그래야 조회 함수 하나로 조회, 수정(변경 감지), 삭제를 모두 처리할 수 있다.
- 제외한 방식
  - crud가 DTO 반환: 변경 감지와 `delete`는 ORM 모델에만 동작해서 수정용 조회 함수가 따로 필요해진다.
  - router에서 변환: router가 변환 책임을 진다.
  - 반환 타입 힌트에 기댄 FastAPI 자동 변환: `ApiResponse` 래핑과 맞지 않는다. 힌트를 빠뜨리면 에러 없이 엉뚱한 형태로 나간다.
- service를 거치지 않는 인증 의존성은 의존성 안에서 변환한다(`dependency-rule.md`).
- 응답 필드는 타입만 지정하고 형식 검증은 하지 않는다.
- 내부 컬럼(`password_hash`, `created_at`/`updated_at` 같은 메타데이터)은 응답 모델에 넣지 않는다.
- **연관 모델의 값은 `AliasPath`로 꺼내 응답을 평평하게 유지한다.** 엔티티에 `@property`를 추가하지 않는다(엔티티가 응답 모양을 알게 된다).

```python
class ItemResponse(BaseSchema):
    created_by: int
    created_by_name: Annotated[str, Field(validation_alias=AliasPath("creator", "name"))]
```
