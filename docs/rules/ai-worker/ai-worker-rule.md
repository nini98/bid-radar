# AI Worker Rule

AI Worker(Python, FastAPI) 작업 규칙이다.
FastAPI 기술 규칙은 `docs/rules/fastapi/`를 따르고, 이 문서는 그중 무엇을 적용하는지와 AI Worker만의 규칙을 정한다.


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

## 2. 분석 흐름

근거와 상황별 결과는 `docs/tasks/EPIC-04-analysis-restructure.md`에 있다. 1차 구현(문서별 호출)은 `docs/tasks/EPIC-03-llm-analysis.md`를 본다.

- 분석 대상은 `analysis_job_attachments`에서 우선순위 순서로 읽는다. 대상 파일을 직접 고르지 않는다(선별은 Spring Boot의 일이다).
- 작업 상태는 조건부 UPDATE로만 바꾼다. 시작은 `PENDING`일 때만, 종료는 `ANALYZING`일 때만 바꾸고, 바뀐 행이 없으면 진행하지 않는다. 같은 작업을 두 번 처리하거나 Spring Boot가 정리한 작업을 덮어쓰지 않기 위함이다.
- Claude를 호출하는 동안 DB 트랜잭션을 열지 않는다. 결과(파일별 기록, 공고 결과, 작업 상태와 사용량)는 한 트랜잭션으로 저장한다.
- 읽은 문서를 모두 한 번의 Claude 호출에 넣는다. 문서 사이의 중복을 합치고 서로 다른 내용을 찾기 위함이다.
- 파일 하나를 읽지 못하면 그 파일의 `document_analyses` 실패 행으로 남기고 나머지 문서로 분석한다. 읽은 문서가 하나도 없으면 Claude를 호출하지 않는다.
- `bid_analyses`는 결과가 끝까지 만들어졌을 때만 바꾼다. 실패하면 이전 결과를 건드리지 않는다.
- 목록의 모든 항목에 출처가 있어야 한다. 출처가 없거나 준 적 없는 문서 번호면 실패로 처리한다.
- Claude를 호출했으면 실패해도 토큰과 비용을 `analysis_jobs`에 기록한다.
- Claude 응답은 `stop_reason`을 먼저 확인하고 Pydantic으로 다시 검증한다. 실패하면 원래 응답을 `analysis_jobs.raw_response`에 남긴다.
- 프롬프트를 바꾸면 `PROMPT_VERSION`을 올린다.
- 작업 단위 자동 재시도는 하지 않는다. 일시 오류 재시도는 Anthropic SDK 기본값에 맡긴다.
- 테스트에서는 실제 Claude를 호출하지 않는다. `get_analysis_context` 의존성을 바꿔 가짜 클라이언트를 넣는다.

---

## 3. 코드 완료 후 점검

`ai-worker-review-rule.md`를 따른다.
