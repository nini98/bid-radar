# EPIC-03 AI Worker 기본 틀

## 목표

문서 분석을 맡을 FastAPI 서버의 뼈대를 만들고, 분석 테이블에만 쓸 수 있는 전용 DB 계정으로 연결한다.

---

## 파트

ai-worker + backend

---

## 참조 Rule

- `docs/rules/ai-worker/ai-worker-rule.md`
- `docs/rules/fastapi/` 중 ai-worker-rule.md §1이 적용하는 파일
- `docs/rules/springboot/flyway-db-migration-rule.md`
- `docs/rules/springboot/config-property-rule.md`

---

## 결정

사용자 확정 (2026-12-17):

- "분석 테이블에만 쓴다"는 규칙을 전용 DB 계정(`bidradar_ai_worker`)의 권한으로 강제한다. 같은 계정을 쓰면 코드 실수로 공고 데이터를 지워도 막을 방법이 없다.

전용 계정의 권한:

| 테이블 | 권한 |
|---|---|
| `bid_notices`, `bid_attachments` | 읽기 |
| `analysis_jobs` | 읽기, 상태·사용량 컬럼 수정. 생성은 Spring Boot만 한다 |
| `document_analyses` | 읽기, 추가 |
| `bid_analyses` | 읽기, 추가, 수정 |
| 그 밖의 테이블 (회원, 회사, 적합도 등) | 없음 |

기술 결정:

- 계정은 V19 마이그레이션이 만든다. 비밀번호는 `AI_WORKER_DB_PASSWORD` 환경변수로 받고, 로컬 기본값을 둔다.
- 서버는 `127.0.0.1`에서만 접속을 받는다.
- 테스트 DB는 Testcontainers로 띄우고 `backend/`의 Flyway SQL을 그대로 실행한다. 스키마가 바뀌면 AI Worker 테스트도 바뀐 구조로 돌아간다.
- DB가 꺼져 있어도 서버는 뜨고, `/health`가 503을 반환한다.

---

## Done Condition

- [x] `GET /health`가 DB 정상이면 200, 연결 실패면 503을 공통 Wrapper로 반환한다
- [x] DB가 다시 켜지면 서버 재시작 없이 `/health`가 회복된다
- [x] 설정값이 빠지면 서버가 시작되지 않고 빠진 키를 알려준다
- [x] 전용 계정으로 분석 테이블에 쓸 수 있고, 공고 수정·회원 조회·DDL은 거부된다
- [x] PR마다 AI Worker 린트와 테스트가 실행된다
- [x] `uv run pytest`, `./gradlew test`가 통과한다

---

## Out of Scope

- 텍스트 추출 (`EPIC-03-text-extraction`)
- ORM 모델, `POST /analyze`, Claude 호출 (`EPIC-03-llm-analysis`)
- Spring Boot와 AI Worker 사이의 호출 보호 (`EPIC-03-analysis-api`)
- AI Worker 컨테이너 이미지. 로컬에서 직접 실행한다

---

## 작업 항목

- [x] V19: 전용 DB 계정과 권한
- [x] FastAPI 앱 뼈대: 설정, DB 엔진, 공통 응답, 예외 처리, 로깅, Request ID
- [x] `/health`
- [x] 테스트 환경과 권한 테스트
- [x] CI 워크플로우 추가
- [x] `docs/dev-setup.md`, AI Worker 규칙, 결정 문서, Notion 05 반영
