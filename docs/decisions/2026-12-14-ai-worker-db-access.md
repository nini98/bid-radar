# AI Worker의 DB 접근 허용 (콜백 반환 방식 폐기)

- 결정일: 2026-12-14 (Epic-3 구현 전)
- 상태: 확정

## 결정

AI Worker(FastAPI)는 Spring Boot와 같은 PostgreSQL에 직접 접근한다. 분석 결과는 HTTP 콜백으로 돌려보내지 않고 DB에 직접 저장한다.

DB 접근 범위는 아래처럼 정한다.

| 항목 | 규칙 |
|---|---|
| 스키마 변경 | Spring Boot(Flyway)만 한다. AI Worker는 기존 테이블에 매핑만 하고 DDL, `create_all()`을 쓰지 않는다 |
| AI Worker가 쓰는 테이블 | `analysis_jobs`(상태 값), `document_analyses`, `bid_analyses` |
| AI Worker가 읽기만 하는 것 | 그 밖의 테이블. 첨부파일 저장 디렉토리(`/var/lib/bid-radar/attachments`, `bid_attachments.storage_path`로 위치를 찾음) |
| 적합도 점수 계산 | 바뀌지 않는다. Spring Boot Rule Engine만 계산한다 (CLAUDE.md 절대 금지 2) |

위 규칙은 DB 권한으로 강제한다(2026-12-17 추가, V19). AI Worker는 전용 계정 `bidradar_ai_worker`로 접속하며, 이 계정은 허용 범위 밖의 쓰기와 DDL을 할 수 없다. 읽기도 공고와 첨부파일 정보로 한정해 회원·회사 정보는 조회할 수 없다.

## 연동 흐름

1. Spring Boot가 첨부파일을 다운로드해 저장 디렉토리에 저장하고, `analysis_jobs`에 `PENDING` 작업을 만든다.
2. Spring Boot가 AI Worker에 `POST /analyze { jobId }`를 보낸다. 작업 번호만 넘기고, 파일이나 첨부파일 목록은 넘기지 않는다.
3. AI Worker는 DB에서 작업과 첨부파일 정보를 읽는다. 파일을 읽어 분석하고, `document_analyses`와 `bid_analyses`에 결과를 쓰고, `analysis_jobs` 상태를 바꾼다.
4. AI Worker가 Spring Boot에 완료 신호를 보낸다. 결과는 이미 DB에 있으므로 신호에는 `jobId`만 담는다.
5. Spring Boot가 `bid_match_results`를 재계산한다.

## 이유

- **기존 설계가 이 프로젝트 조건에서는 과했다:** 기존 설계는 "AI Worker는 DB에 접근하지 않고 결과를 콜백으로만 반환한다"였다. 그래서 결과를 받으려고 콜백 API, 내부 인증 키, 콜백 재시도, `CALLBACK_FAILED` 상태, 복구용 폴링 스케줄러가 필요했다. 하지만 이 프로젝트는 로컬 PC 한 대, DB 하나로 돈다(`2026-12-14-aws-to-local.md`). AI Worker도 FastAPI로 만든 또 하나의 백엔드다.
- **통합 DB는 흔한 방식이다:** 여러 모듈이 같은 DB를 공유하는 방식은 사내 시스템(ERP, 배치)에서 흔하다. 기존 설계가 지키려던 것(LLM 실패가 공고, 회사, 적합도 데이터를 오염시키지 않는 것)은 테이블별 쓰기 담당을 나눠도 지킬 수 있다.
- **실패 처리가 단순해진다:** 완료 신호가 유실돼도 결과는 DB에 남아 있다. Spring Boot가 `analysis_jobs` 상태를 보고 재계산만 다시 하면 된다.

## 대가와 주의점

- **스키마 결합:** 테이블 구조가 바뀌면 Python 모델도 함께 고쳐야 한다. Flyway 마이그레이션을 바꿀 때 AI Worker 매핑을 같이 확인한다.
- **같은 작업의 중복 처리:** 같은 작업을 두 번 처리하지 않도록 `analysis_jobs`를 가져갈 때 행 잠금(`with_for_update()`)이나 조건부 상태 갱신을 쓴다.
- **나중에 분산 환경으로 갈 때:** AI Worker를 다른 서버로 분리하면 DB 접속 경로와 파일 공유 방식을 다시 정해야 한다. 지금은 범위 밖이다.

## 바꾼 문서

CLAUDE.md 절대 금지 1·3, AGENTS.md(리뷰 우선순위, 심각도, AI Worker 리뷰 기준), `docs/rules/self-review-rule.md`, `docs/rules/ai-worker/ai-worker-rule.md`, `docs/rules/ai-worker/ai-worker-review-rule.md`, Notion "05. AI Worker 분석 흐름 설계".
