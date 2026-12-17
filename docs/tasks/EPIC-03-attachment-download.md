# EPIC-03 첨부파일 선별과 다운로드

## 목표

공고의 첨부파일 중 AI가 분석할 문서를 최대 3개 골라 로컬 저장소에 받는다.

---

## 파트

backend

---

## 참조 Rule

- `docs/rules/springboot/architecture-rule.md`
- `docs/rules/springboot/config-property-rule.md`
- `docs/rules/springboot/entity-rule.md`
- `docs/rules/springboot/logging-rule.md`
- `docs/rules/springboot/testing-rule.md`
- `docs/rules/springboot/transaction-rule.md`

---

## 결정

기획 결정 (2026-12-17 사용자 확정, 로컬 DB의 파일명 5,023개 근거):

- 이름이 같고 형식만 다른 파일은 같은 문서로 보고 하나만 고른다. 이런 문서가 1,006건 있어, 그대로 두면 같은 문서를 두 번 분석한다.
- 제안요청·과업·공고 같은 핵심 단어가 있으면 제외 단어가 함께 있어도 고른다. "제안요청서+입찰서류양식.hwp", "양식어장" 공사 공고문이 제외되는 것을 막는다.
- 종류를 알 수 있는 문서가 없으면 나머지 문서라도 고른다.

기술 결정:

- 우선순위는 제안요청서 → 과업지시서·규격서·사양서·시방서·구매설명서 → 공고문 → 평가기준이다.
- 같은 문서는 PDF, HWPX, HWP 순으로 고른다. 한글 파일은 추출 도구에 따라 표가 빠질 수 있어 정한 임시 기준이며, `EPIC-03-text-extraction`에서 실제 추출 결과로 재검토한다.
- 임시 파일로 끝까지 받은 뒤 이름을 바꾼다. 최종 경로에는 완전한 파일만 존재한다.
- 다운로드 중에는 트랜잭션을 열지 않고, 결과 기록만 파일별 짧은 트랜잭션으로 처리한다.
- 저장 위치, 파일 크기 상한(50MB), 최대 파일 수(3개), 제한 시간은 `app.attachment` 설정으로 둔다.

---

## 상황별 결과

| 상황 | `AttachmentPreparation` |
|---|---|
| 모두 받음 | `readyAttachmentIds`에 전부 |
| 일부만 받음 | 받은 파일은 `readyAttachmentIds`, 못 받은 파일은 `failedAttachmentIds` |
| 하나도 못 받음 | `failedAttachmentIds`에만 있음 |
| 분석할 파일이 없음 | 둘 다 비어 있음 (`hasNoTarget()`) |

---

## Done Condition

- [x] 파일명에 따라 우선순위대로 최대 3개를 고른다
- [x] 같은 문서 중복, 제외 단어 예외, 나머지 문서 선택 규칙이 동작한다
- [x] 이미 받은 파일은 다시 요청하지 않는다. 파일만 사라졌으면 같은 경로에 다시 받는다
- [x] 서버 오류, 빈 파일, 크기 초과, 중간 끊김, 시간 초과는 실패로 처리하고 파일을 남기지 않는다
- [x] 하나가 실패해도 나머지는 저장된다
- [x] Notion 04 §8에 선별 규칙이 반영된다
- [x] `./gradlew test`가 통과한다

---

## Out of Scope

- 분석 요청 API와 화면 연결 (`EPIC-03-analysis-api`, `EPIC-03-analysis-frontend`)
- 어떤 파일이 이번 분석 대상인지, 받지 못한 파일이 무엇인지 AI Worker와 화면에 전달하는 방법 (`EPIC-03-llm-analysis`, `EPIC-03-analysis-api`에서 정한다)
- ZIP, DOCX, 엑셀 분석 (2차 이후)
- 받은 파일 정리와 삭제

---

## 작업 항목

- [x] `AttachmentProperties` 설정 추가
- [x] `AnalysisTargetSelector` 선별 규칙 구현
- [x] `AttachmentDownloader` 다운로드와 저장 구현
- [x] `AttachmentPreparationService`로 선별, 다운로드, 기록 연결
- [x] 단위 테스트와 WireMock 테스트 작성
- [x] `docs/dev-setup.md`에 저장 폴더 생성 절차 추가
- [x] Notion 04 §8 반영
