# EPIC-03 AI 분석 테이블 준비

## 목표

AI 문서 분석의 작업 이력과 결과를 저장할 테이블을 만들고, 첨부파일 저장 경로 컬럼을 로컬 저장 기준 이름으로 바꾼다.

---

## 파트

backend

---

## 참조 Rule

- `docs/rules/springboot/architecture-rule.md`
- `docs/rules/springboot/entity-rule.md`
- `docs/rules/springboot/flyway-db-migration-rule.md`
- `docs/rules/springboot/postgres-rule.md`
- `docs/rules/springboot/testing-rule.md`

---

## 결정

기획 결정 (2026-12-17 사용자 확정):

- 다시 분석했는데 실패하면 이전에 성공한 결과를 그대로 보여준다.
- 화면에 보여줄 5개 항목(요약, 자격 요건, 제출 서류, 위험 요소, 체크리스트)만 저장한다. 점수에만 쓸 항목은 2차에서 추가하며, 1차에 분석한 공고는 그때 다시 분석해야 한다.

기술 결정:

- 진행 상태는 `analysis_jobs`에만 둔다. 상태 이름은 Notion 05 §18 기준(`PENDING`, `ANALYZING`, `COMPLETED`, `PARTIAL`, `FAILED`)이다.
- 같은 공고에 진행 중(`PENDING`, `ANALYZING`)인 작업은 부분 유니크 인덱스로 하나만 허용한다.
- `document_analyses`는 작업별로 행을 쌓는다 (`analysis_job_id` + `bid_attachment_id` 유일). 재분석 실패가 이전 성공 결과를 덮어쓰지 않고, 이번 분석에서 빠진 문서를 작업 단위로 알 수 있다.
- `bid_analyses`는 공고당 한 행이며 성공한 결과만 담는다. 어느 작업의 결과인지 `analysis_job_id`로 남긴다.
- 결과 테이블은 AI Worker만 쓰므로 Spring Boot 엔티티는 읽기 전용(`@Immutable`)으로 둔다.

---

## Done Condition

- [x] `bid_attachments.s3_key`가 `storage_path`로 바뀌고 기존 행이 유지된다
- [x] `analysis_jobs`, `document_analyses`, `bid_analyses`가 Flyway로 생성되고 엔티티와 구조가 일치한다
- [x] 같은 공고에 진행 중인 분석이 있으면 새 작업이 저장되지 않는다
- [x] 이전 분석이 끝났거나 실패했으면 새 작업을 저장할 수 있다
- [x] Notion 02·05에 테이블 구조와 상태 값이 반영된다
- [x] `./gradlew test`가 통과한다

---

## Out of Scope

- 첨부파일 선별과 다운로드 (`EPIC-03-attachment-download`)
- 분석 요청·조회 API, Repository, 멈춘 작업 처리 (`EPIC-03-analysis-api`)
- `bid_attachments.is_analyzed` 정리: AI Worker가 쓸 수 없는 컬럼이라 `EPIC-03-analysis-api`에서 분석 결과 기준으로 바꾼다. 그때까지 기존처럼 항상 `false`다

---

## 작업 항목

- [x] V17: `s3_key` 이름 변경, `BidAttachment` 수정
- [x] V18: 분석 테이블 3개 생성
- [x] `analysis` 도메인 엔티티와 상태 enum 추가
- [x] 매핑·제약 통합 테스트 작성
- [x] Notion 02·05 반영
