# Scheduler Rule

앱 안에서 주기 작업(잡)을 실행하는 규칙이다.

---

## 1. 라이브러리

**APScheduler 3.x의 `BackgroundScheduler`를 쓴다.**

- 앱이 동기(`def` + 동기 DB)라서 이벤트 루프와 엮일 필요가 없다. 잡은 백그라운드 스레드에서 실행된다.
- **의존성은 `apscheduler>=3.11,<4`로 상한을 고정한다.** 4.x는 API가 완전히 다르고 아직 알파다. 검색할 때 4.x 문서와 섞이지 않게 주의한다.

---

## 2. 위치

- 잡 함수는 도메인의 `jobs.py`에 둔다. 예: `{domain}/jobs.py`의 `purge_old_items`
- 스케줄러 생성과 잡 등록은 `app/scheduler.py`의 `create_scheduler(engine, settings)`에 모은다.

```python
# 컨테이너 기본 시간대는 UTC라, 지정하지 않으면 "자정"이 의도한 시간대의 자정이 아니다
TIMEZONE = "Asia/Seoul"

def create_scheduler(engine: Engine, settings: Settings) -> BackgroundScheduler:
    scheduler = BackgroundScheduler(timezone=TIMEZONE)
    scheduler.add_job(
        purge_old_items,
        CronTrigger(hour=0, minute=0, timezone=TIMEZONE),
        args=[engine, settings.retention_days],
        id="purge_old_items",
    )
    return scheduler
```

- **시간대를 명시한다.** 컨테이너 기본 시간대는 UTC라서, 지정하지 않으면 한국 시간 자정이 아니라 오전 9시에 실행된다.
- 시간대는 설정값이 아니라 `scheduler.py`의 상수다. 환경마다 바뀌는 값이 아니다.
- 잡에는 `id`를 붙인다.

---

## 3. 시작과 종료

**lifespan에서 시작하고 종료한다. 종료는 스케줄러 → 엔진 순서다.**

- `scheduler.shutdown()`은 실행 중인 잡이 끝날 때까지 기다린다. 그래서 잡 도중에 엔진이 닫히지 않는다.
- 시작할 때 잡별 다음 실행 시각을 `info`로 남긴다. 시간대 설정이 맞는지 로그로 확인할 수 있다.

**스케줄러 사용 여부는 필수 설정 `scheduler_enabled`(bool)로 정한다.**

- 테스트에서는 끈다.
- 워커나 컨테이너가 여러 개면 한 곳만 켠다. 모두 켜면 같은 잡이 중복 실행된다.

---

## 4. 잡 함수

**잡은 요청 밖에서 실행되므로 `get_db`를 쓰지 않는다.** 엔진을 인자로 받아 세션을 직접 열고 직접 commit한다.

```python
def purge_old_items(engine: Engine, retention_days: int, now: datetime | None = None) -> int:
    now = now or datetime.now(UTC)
    cutoff = now - timedelta(days=retention_days)

    with Session(engine) as db:
        deleted = crud.delete_items_created_before(db, cutoff)
        db.commit()

    logger.info("퍼지: %s(UTC) 이전 %d건 삭제", cutoff.strftime("%Y-%m-%d %H:%M:%S"), deleted)
    return deleted
```

- **설정을 직접 읽지 않고 값을 인자로 받는다.** 등록할 때 `settings`에서 꺼내 넘긴다(`config-rule.md` 3절).
- **기준 시각을 `now` 인자로 받는다.** 생략하면 현재 시각이다. 테스트에서 기준 시각을 넣을 수 있다.
- 잡은 service를 거치지 않고 crud를 직접 호출한다. 이것이 의존 방향의 정해 둔 예외다(`structure-rule.md` 3절).
- 처리 결과(건수)를 반환하고 `info` 로그로 남긴다. 요청 밖이라 로그의 Request ID는 `-`다.
- 여러 행 삭제는 `delete()` 문 한 번으로 하고 `rowcount`를 받는다(`database-rule.md` 4절).

---

## 5. 개발 중 확인

**코드는 그대로 두고, 확인용 스크립트에서 등록된 잡의 트리거만 짧은 주기로 바꿔 실행한다.**

```python
scheduler.reschedule_job("purge_old_items", trigger=CronTrigger(minute="*"))
```

- 확인하려고 운영 코드의 트리거를 바꾸지 않는다.
- 잡 로직은 스케줄러 없이 함수를 직접 호출해서 테스트한다(`testing-rule.md`).
