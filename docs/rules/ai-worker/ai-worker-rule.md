# AI Worker Rule

AI Worker(Python, FastAPI) 작업 규칙이다.
FastAPI 기술 규칙은 `docs/rules/fastapi/`를 따르고, 이 문서는 그중 무엇을 적용하는지와 AI Worker만의 규칙을 정한다.

> AI Worker 업무 규칙(분석 흐름, Chunk, 콜백, 재시도)은 Epic-3 착수 시 이 문서에 추가한다.

---

## 1. 적용 범위

AI Worker는 DB에 직접 접근하지 않고, 사용자 인증과 상태 관리를 하지 않는다(CLAUDE.md 절대 금지 1·3, Notion "05. AI Worker 설계" §18). 그래서 `fastapi/` 규칙 중 일부만 적용한다.

| 규칙 파일 | 적용 | 비고 |
|---|---|---|
| `structure-rule.md` | 적용 | `models.py`, `crud.py`, `database.py`는 두지 않는다. 의존 방향은 `router → service` |
| `response-rule.md` | 적용 | 모든 API 응답은 공통 Wrapper (CLAUDE.md 절대 금지 4) |
| `schema-rule.md` | 적용 | LLM 응답 JSON 검증도 Pydantic 모델로 한다 |
| `config-rule.md` | 적용 | |
| `logging-rule.md` | 적용 | |
| `testing-rule.md` | 일부 | 적용: 1절(통합 테스트 중심), 2절(테스트 설정), 4절(`dependency_overrides`, `monkeypatch`), 5절(시각), 6절. 제외: 3절의 테스트 DB 정리와 로그인 픽스처 |
| `dependency-rule.md` | 일부 | 적용: 1절(의존성에 두는 것). 제외: 2~6절 (`get_db`, 로그인, 권한 의존성 없음) |
| `database-rule.md` | 제외 | DB 직접 접근 금지 |
| `security-rule.md` | 제외 | 비밀번호, 로그인, 쿠키 없음 |
| `scheduler-rule.md` | 제외 | 미완료 작업 탐지와 재요청은 Spring Boot 스케줄러가 맡는다 |

- 제외한 규칙이 필요해지는 변경(DB 접근, 사용자 인증, 앱 내부 스케줄러)은 위 설계 원칙을 바꾸는 일이다. 구현하기 전에 사용자 확인을 받는다.

---

## 2. 코드 완료 후 점검

`ai-worker-review-rule.md`를 따른다.
