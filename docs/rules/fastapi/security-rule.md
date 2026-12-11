# Security Rule

비밀번호, 로그인, 쿠키, 인증과 인가 실패 처리 규칙이다.
인증 방식(세션, 토큰)은 프로젝트마다 정한다. 이 문서는 방식과 관계없이 지킬 것과, 쿠키를 쓸 때 지킬 것을 다룬다.

---

## 1. 비밀번호 해싱

**비밀번호는 `pwdlib`의 Argon2로 해싱한다.** 해싱 함수는 도메인의 `security.py`에 둔다.

```python
password_hash = PasswordHash.recommended()   # Argon2

def hash_password(plain: str) -> str:
    return password_hash.hash(plain)

def verify_password(plain: str, hashed: str) -> bool:
    return password_hash.verify(plain, hashed)
```

- `passlib`은 쓰지 않는다. 유지보수가 중단됐다.
- 해시 컬럼(`password_hash`)은 응답 모델에 넣지 않는다.

---

## 2. 로그인 실패

**계정이 없을 때와 비밀번호가 틀렸을 때 같은 `ResultCode`(401)로 응답한다.** 메시지로 계정이 있는지 드러나지 않게 한다.

**계정이 없을 때도 비밀번호 검증을 한 번 수행한다(더미 해시).** 응답 시간 차이로 계정이 있는지 드러나지 않게 한다(타이밍 공격 방지).

```python
# security.py: import 시 한 번만 해싱, 같은 Argon2 파라미터
DUMMY_HASH = hash_password("dummy_str_1234!")

# service.py
user = crud.select_user_by_email(db, data.email)
if user is None:
    verify_password(data.password, DUMMY_HASH)   # 결과는 쓰지 않음. 지우면 응답 속도로 가입 여부가 드러남
    raise ApiException(ResultCode.INVALID_CREDENTIALS)
if not verify_password(data.password, user.password_hash):
    raise ApiException(ResultCode.INVALID_CREDENTIALS)
```

- 확인한 결과: 두 실패 경로 모두 50~60ms 정도로 응답 시간이 같다.

---

## 3. 입력 크기 제한

**해싱하는 입력에는 최대 길이를 둔다.** Argon2는 입력이 길수록 비싸서 긴 문자열로 서버를 괴롭힐 수 있다.

```python
class LoginRequest(BaseSchema):
    email: EmailStr
    password: Annotated[str, Field(min_length=1, max_length=128)]   # 정책이 아니라 크기 제한
```

- 가입은 정책(최소 길이)과 크기 제한을 함께 둔다. 예: `min_length=8, max_length=128`
- 로그인은 정책을 검사하지 않고 크기 제한만 둔다.

---

## 4. 쿠키

**쿠키 옵션(이름, `path`, `httponly`, `samesite`)은 도메인의 `constants.py`에 상수로 모은다.**

```python
SESSION_COOKIE_NAME = "session_id"
SESSION_COOKIE_PATH = "/"
SESSION_COOKIE_HTTPONLY = True
SESSION_COOKIE_SAMESITE = "lax"
```

- 쿠키는 router가 `Response.set_cookie()` / `delete_cookie()`로 다룬다. service는 값(세션 ID)만 반환한다.
- **`delete_cookie()`에도 `set_cookie()`와 같은 옵션을 넘긴다.** 브라우저는 (이름, domain, path)로 쿠키를 구분하므로 `path`가 다르면 지워지지 않는다. 그래서 옵션을 한곳에 모은다.
- `max_age`는 만료 설정값으로 계산한다. 서버 쪽 만료와 같은 값을 쓴다.
- **`Secure`는 설정값(`cookie_secure`)으로 분기한다.** 로컬은 HTTP라 끄고, 운영은 HTTPS와 함께 켠다.
- CSRF는 `SameSite=Lax`로 기본 대응한다. 운영에서 더 필요하면 Origin 헤더 검사나 CSRF 토큰을 검토한다.

**세션 ID는 `secrets` 모듈로 만든다.** 예: `secrets.token_urlsafe(32)`

---

## 5. 로그아웃

**로그아웃은 멱등이다. 쿠키가 없거나 만료됐어도 200을 반환한다.**

- 이미 로그아웃 상태면 목적은 달성된 것이다.
- 그래서 로그아웃 API는 인증 의존성을 쓰지 않고 쿠키를 직접 받는다. 인증 의존성을 쓰면 만료된 세션으로 로그아웃할 때 401이 난다.
- 쿠키가 있을 때만 서버 쪽 세션을 삭제하고 commit한다. `delete_cookie()`는 항상 호출한다.

---

## 6. 401과 403

| 상황 | 응답 |
|---|---|
| 인증 정보 없음, 잘못됨, 만료 | 401 `UNAUTHORIZED` (구분하지 않음) |
| 로그인 실패 | 401 `INVALID_CREDENTIALS` |
| 로그인은 됐지만 권한 없음 | 403 `FORBIDDEN` |

- 401은 인증 의존성이, 403은 권한 의존성이 던진다(`dependency-rule.md`).
- 공개 API와 인증이 필요한 API는 라우터 묶음으로 나눈다(`dependency-rule.md` 3절).
