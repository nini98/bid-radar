# FastAPI Review Rule

FastAPI 코드를 완성한 뒤 점검할 항목이다. 이 폴더의 규칙 파일에서 뽑았고, 새 규칙은 없다.
항목의 이유와 예시는 각 섹션 제목에 적힌 규칙 파일을 본다.

---

## 1. 구조 (`structure-rule.md`)

- 새 파일이 도메인 폴더 안에 있는가? 여러 도메인이 쓰는 것만 `app/` 바로 아래에 있는가?
- router가 crud를 직접 호출하지 않는가? (정해 둔 예외는 인증 의존성과 스케줄러 잡뿐)
- router에 업무 판단(404, 409)이나 모델 → DTO 변환이 없는가?
- service가 `Request`, `Response`, 쿠키 같은 HTTP 객체를 다루지 않는가?
- 업무 규칙 위반(404, 409)을 의존성이 아니라 service가 판단하는가?
- 도메인 사이 import가 한 방향인가? 순환 import가 없는가?
- `main.py`에 등록 말고 다른 로직이 없는가?
- `async def` 안에 동기 DB 호출이나 블로킹 호출이 없는가? 미들웨어에서 DB를 호출하지 않는가?

---

## 2. 응답과 예외 (`response-rule.md`)

- 모든 엔드포인트가 `ApiResponse[...]`를 반환하는가? 반환 타입 힌트가 있는가?
- 반환 타입과 같은 `response_model`을 데코레이터에 또 쓰지 않았는가?
- 성공 응답이 모두 HTTP 200인가? (생성 API도 201 아님)
- 업무 실패를 `ApiException(ResultCode)`로 던지는가? `HTTPException`을 쓰거나 실패 응답을 직접 만들지 않는가?
- 새 실패 상황에 맞는 `ResultCode` 항목이 있는가? 쓰지 않는 항목은 지웠는가?
- 500 응답의 `data`에 예외 메시지, 스택 트레이스, SQL이 들어가지 않는가?

---

## 3. 스키마 (`schema-rule.md`)

- 요청/응답 모델이 `BaseSchema`를 상속하는가? 모델마다 따로 `model_config`를 두지 않았는가?
- 이름이 `~Request` / `~Response` 형식인가?
- 사용자가 정하면 안 되는 값(`role`, 등록자 등)이 요청 모델에 없는가?
- 문자열 입력에 최대 길이가 있는가?
- 필드 사이 검증이 `model_validator`에 있는가?
- 검색 조건을 모델 하나로 `Annotated[Model, Query()]`로 받는가?
- 시각 필드가 `UtcDatetime`인가?
- 내부 컬럼(`password_hash`, 메타데이터)이 응답 모델에 없는가?
- ORM 모델 → 응답 모델 변환을 service에서 `model_validate`로 하는가?
- ORM이나 필드 대입에 넘기는 `model_dump()`에 `by_alias=False`가 있는가?

---

## 4. 의존성 (`dependency-rule.md`)

- 새 도메인 라우터가 `app/router.py`의 올바른 묶음(공개 / 로그인 필요)에 들어갔는가?
- 로그인 확인을 API마다 반복하지 않고 라우터 묶음에서 하는가?
- 특정 역할이 필요한 API에 `dependencies=[Depends(require_role(...))]`가 있는가?
- 인증 쿠키나 헤더를 `str | None = None`으로 받고 직접 401을 던지는가?
- service나 crud를 `Depends`로 주입하지 않았는가?
- 스케줄러 잡이나 스크립트에서 `get_db`를 쓰지 않는가?

---

## 5. DB (`database-rule.md`, DB를 쓰는 서비스만)

- 2.0 스타일(`select()`, `Mapped`)만 쓰는가? `session.query()`나 `Column(...)`이 없는가?
- **쓰기 service가 함수 끝에서 `db.commit()`을 한 번 호출하는가?**
- crud와 `get_db`에서 commit하지 않는가?
- `with db.begin()` 블록을 쓰지 않았는가?
- crud 함수 이름이 `select_` / `insert_` / `update_` / `delete_` / `exists_` + `_by_조건` 형식인가?
- crud가 예외를 던지지 않고 `None`을 반환하는가? 404는 service의 `_get_..._or_404()`가 맡는가?
- 한 건 수정이 변경 감지(조회한 엔티티 값 변경)로 되어 있는가? 한 건 수정에 `update()` 문을 쓰지 않았는가?
- 새 `relationship`이 `lazy="raise"`인가? 연관 값을 쓰는 조회에 `joinedload`가 있는가?
- 동적 검색 조건이 `_search_conditions()`에 모여 있고, 목록 조회와 COUNT가 함께 쓰는가?
- 정렬에 사용자 입력 문자열이 아니라 허용값 → 컬럼 매핑을 쓰는가? 두 번째 정렬로 `id desc`가 붙어 있는가?
- DB 기본값이 있는 컬럼에 `server_default`가 있는가? 모델에 UNIQUE, CHECK, 인덱스를 중복으로 적지 않았는가?
- 행 잠금(`with_for_update()`)을 썼다면 세 조건을 모두 만족하는가?
- 짧은 만료처럼 정확해야 하는 시각 비교를 DB 시계(UTC 함수)로 하는가?

---

## 6. 보안 (`security-rule.md`)

- 비밀번호를 `pwdlib` Argon2로 해싱하는가?
- 로그인 실패(계정 없음, 비밀번호 틀림)가 같은 `ResultCode`인가? 계정이 없을 때 더미 해시 검증을 하는가?
- 해싱하는 입력에 최대 길이가 있는가?
- 쿠키 옵션이 상수로 한곳에 있는가? `delete_cookie()`에 `set_cookie()`와 같은 옵션을 넘기는가?
- 쿠키 `Secure`가 설정값으로 분기되는가?
- 인증 실패는 401, 권한 없음은 403으로 구분되는가?

---

## 7. 설정 (`config-rule.md`)

- 새 설정에 기본값이 없는가(필수)? 타입으로 범위를 제한했는가?
- 환경마다 바뀌지 않는 값을 설정이 아니라 상수로 두었는가?
- 잡이나 crud가 설정을 직접 읽지 않고 값을 인자로 받는가?
- 새 키를 `.env.example`에도 추가했는가?

---

## 8. 로그 (`logging-rule.md`)

- `print`가 아니라 `logging.getLogger(__name__)`을 쓰는가? 메시지를 `%s` 인자로 넘기는가?
- 예외 로그를 핸들러에서 한 번만 남기는가? service나 router에서 잡아서 로그를 남기고 다시 던지지 않는가?
- 정상 요청 흐름에 로그를 남기지 않는가? 접근 로그를 새로 만들지 않았는가?
- DB 접속 URL 같은 값을 남길 때 비밀번호를 가렸는가?

---

## 9. 스케줄러 (`scheduler-rule.md`, 잡을 추가했을 때)

- 잡 함수가 도메인 `jobs.py`에 있고, 등록은 `app/scheduler.py`에 있는가?
- 트리거에 시간대가 명시되어 있는가?
- 잡이 엔진을 받아 세션을 직접 열고 직접 commit하는가?
- 기준 시각을 `now` 인자로 받는가?
- 잡이 처리 건수를 반환하고 `info`로 남기는가?

---

## 10. 테스트 (`testing-rule.md`)

- `uv run pytest`가 통과하는가?
- 새 도메인 라우터에 비로그인 401 테스트가 있는가?
- 새 쓰기 API가 응답 코드뿐 아니라 저장 값까지 확인하는가?
- 새 유형의 실패(처음 나오는 422, 404, 409, 403 경로)에 대표 테스트가 있는가?
- `dependency_overrides`를 `monkeypatch.setitem`으로 넣었는가?
- 현재 시각에 따라 결과가 달라지는 로직이 기준 시각을 주입받아 테스트되는가?
