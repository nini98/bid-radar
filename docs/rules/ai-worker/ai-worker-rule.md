# AI Worker Rule

AI Worker(Python, FastAPI) 작업 규칙이다.
FastAPI 기술 규칙은 `docs/rules/fastapi/`를 따르고, 이 문서는 그중 무엇을 적용하는지와 AI Worker만의 규칙을 정한다.

> AI Worker 업무 규칙(분석 흐름, Chunk, 재시도)은 Epic-3 착수 시 이 문서에 추가한다.

---

## 1. 적용 범위

AI Worker는 Spring Boot와 같은 PostgreSQL을 쓰되, 분석 테이블(`analysis_jobs` 상태, `document_analyses`, `bid_analyses`)에만 쓰고 나머지는 읽기만 한다. 스키마는 Spring Boot의 Flyway만 바꾼다. 사용자 인증은 하지 않는다(CLAUDE.md 절대 금지 1·3, Notion "05. AI Worker 설계" §18, `docs/decisions/2026-12-14-ai-worker-db-access.md`). 그래서 `fastapi/` 규칙 중 일부만 적용한다.

| 규칙 파일 | 적용 | 비고 |
|---|---|---|
| `structure-rule.md` | 적용 | |
| `response-rule.md` | 적용 | 모든 API 응답은 공통 Wrapper (CLAUDE.md 절대 금지 4) |
| `schema-rule.md` | 적용 | LLM 응답 JSON 검증도 Pydantic 모델로 한다 |
| `config-rule.md` | 적용 | |
| `logging-rule.md` | 적용 | |
| `testing-rule.md` | 일부 | 제외: 3절의 로그인 픽스처. 테스트 DB는 Testcontainers로 띄우고 `backend/`의 Flyway SQL을 버전 순으로 실행해 만든다(`tests/conftest.py`) |
| `dependency-rule.md` | 일부 | 적용: 1절, 2절(`get_db`), 6절. 제외: 3~5절 (로그인, 권한 의존성 없음) |
| `database-rule.md` | 적용 | 모델은 Flyway가 만든 기존 테이블에 매핑만 한다. `create_all()`, DDL 금지 |
| `security-rule.md` | 제외 | 비밀번호, 로그인, 쿠키 없음 |
| `scheduler-rule.md` | 제외 | 미완료 작업 탐지와 재요청은 Spring Boot 스케줄러가 맡는다 |

- 첨부파일은 Spring Boot가 저장한 디렉토리(`/var/lib/bid-radar/attachments`, 설정값)에서 `bid_attachments.storage_path`로 찾아 읽기만 한다.
- 텍스트 추출은 `app/extraction/service.py`의 `extract_text()`만 쓴다. PDFium은 여러 스레드에서 동시에 호출할 수 없어 `pdf.py`의 잠금 밖에서 `pypdfium2`를 직접 부르지 않는다.
- 실제 공고 첨부파일은 담당자 연락처가 들어 있어 저장소에 커밋하지 않는다. 테스트 파일은 코드로 만든다.
- DB에는 전용 계정 `bidradar_ai_worker`로 접속한다. 허용 범위 밖 쓰기와 DDL은 DB가 거부한다. 새 테이블이나 컬럼에 접근해야 하면 Flyway 마이그레이션에서 필요한 권한만 추가한다.
- 위 범위를 넘는 변경(허용 테이블 밖 쓰기, 사용자 인증, 앱 내부 스케줄러)은 설계 원칙을 바꾸는 일이다. 구현하기 전에 사용자 확인을 받는다.

---

## 2. 코드 완료 후 점검

`ai-worker-review-rule.md`를 따른다.
