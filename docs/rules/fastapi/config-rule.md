# Config Rule

설정값을 정의하고 읽는 규칙이다.

---

## 1. `Settings`

**설정은 `app/config.py`의 pydantic-settings `Settings` 클래스 하나로 정의한다.**

```python
class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_env: Literal["local", "prod"]
    log_level: Literal["DEBUG", "INFO", "WARNING", "ERROR"]

    db_host: str
    db_port: int
    db_user_password: str

    session_expire_minutes: PositiveInt
    cookie_secure: bool


@lru_cache
def get_settings() -> Settings:
    return Settings()
```

- **기본값을 두지 않고 모두 필수로 한다.** 값이 빠지면 앱이 시작할 때 바로 실패한다. 운영에서 기본값으로 잘못 뜨는 일을 막는다.
- 타입으로 범위를 제한한다. 정해진 값 중 하나면 `Literal`, 양수면 `PositiveInt`를 쓴다.
- `extra="ignore"`: `.env`를 docker compose 같은 다른 도구와 같이 쓸 때 앱이 모르는 키가 있어도 실패하지 않는다.
- 설정은 `get_settings()`로 읽는다(`@lru_cache`로 한 번만 생성).

---

## 2. 설정값과 상수의 구분

**환경마다 바뀌는 값만 설정에 둔다.** 바뀌지 않는 값은 쓰는 모듈의 상수로 둔다.

| 설정 (`Settings`) | 상수 (모듈) |
|---|---|
| DB 접속 정보, 로그 레벨, 만료 시간, 보관 기간, 쿠키 `Secure` 여부, 스케줄러 사용 여부 | 쿠키 이름과 옵션, 스케줄러 시간대 |

- 단위가 있는 설정은 이름에 단위를 넣는다. 예: `session_expire_minutes`, `retention_days`
- 하나의 설정값에서 여러 값을 계산한다. 예: 세션 만료(분)로 DB 만료 시각과 쿠키 `max_age`(초)를 함께 계산한다.

---

## 3. 설정을 읽는 위치

**설정은 바깥 계층(router, lifespan, 스케줄러 등록)에서 읽고, 안쪽(잡, crud)에는 값으로 넘긴다.**

```python
# scheduler.py: 등록할 때 설정에서 꺼내 인자로 넘김
scheduler.add_job(purge_old_items, ..., args=[engine, settings.retention_days])

# jobs.py: 설정을 직접 읽지 않음
def purge_old_items(engine: Engine, retention_days: int, now: datetime | None = None) -> int: ...
```

- 값으로 받으면 테스트에서 설정을 바꾸지 않고도 다른 값을 넣을 수 있다.

---

## 4. `.env`와 `.env.example`

- `.env`는 커밋하지 않는다(`.gitignore`). 컨테이너 이미지에도 넣지 않고 실행할 때 주입한다.
- **`.env.example`에는 모든 키를 나열하고 실제 비밀이 아닌 예시 값을 둔다.** 키가 추가되면 함께 갱신한다.
- 환경변수가 `.env`보다 우선한다. 테스트와 컨테이너에서는 필요한 키만 환경변수로 덮어쓴다.

```
APP_ENV=local
LOG_LEVEL=INFO
DB_HOST=localhost
DB_USER_PASSWORD=changeme
SESSION_EXPIRE_MINUTES=60
COOKIE_SECURE=false
```
