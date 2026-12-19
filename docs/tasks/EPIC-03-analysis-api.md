# EPIC-03 분석 요청·조회 API

## 목표

사용자가 공고의 AI 분석을 요청하고, 진행 상태와 결과를 조회할 수 있는 Spring Boot API를 만든다. 끝나지 못한 작업은 실패로 정리해 다시 요청할 수 있게 한다.

---

## 파트

backend

---

## 참조 Rule

- `docs/rules/springboot/architecture-rule.md`
- `docs/rules/springboot/api-response-rule.md`, `dto-response-rule.md`, `exception-rule.md`
- `docs/rules/springboot/mapper-rule.md`
- `docs/rules/springboot/entity-rule.md`, `repository-rule.md`
- `docs/rules/springboot/transaction-rule.md`
- `docs/rules/springboot/config-property-rule.md`
- `docs/rules/springboot/external-api-rule.md`
- `docs/rules/springboot/logging-rule.md`
- `docs/rules/springboot/testing-rule.md`

---

## 불변조건

사용자 확정 (2026-12-19).

1. AI Worker가 꺼져 있거나 분석이 실패해도 공고 목록, 상세, 적합도 점수는 평소대로 보인다.
2. 한 공고에 진행 중인 분석은 하나뿐이다. 연타하거나 동시에 요청해도 작업은 하나만 생기고 Claude도 한 번만 호출된다.
3. 요청한 분석은 반드시 끝난다. 서버 재시작, AI Worker 연결 실패나 중단에도 일정 시간이 지나면 실패가 되어 다시 요청할 수 있다.
4. Spring Boot가 작업을 실패로 정리할 때, AI Worker가 정상적으로 진행 중이거나 이미 끝낸 작업은 건드리지 않는다.
5. 분석할 첨부파일이 없는 공고는 작업을 만들지 않고 이유를 알린다.
6. 마지막 분석이 실패해도 이전에 성공한 결과는 계속 보이고, 그것이 이전 결과라는 사실도 알 수 있다.
7. 자동 재시도는 하지 않는다.

---

## 결정

### 기획 결정 (사용자 확정, 2026-12-19)

| 결정 | 내용 |
|---|---|
| 다운로드 시점 | 버튼에는 바로 "분석 중"으로 응답하고, 다운로드는 그 뒤에 진행한다. 하나도 받지 못하면 몇 초 뒤 실패로 바뀌고 파일마다 이유가 보인다 |
| 멈춘 작업 | 요청 후 30분이 지나도 끝나지 않은 작업은 "분석이 제한 시간 안에 끝나지 않았습니다."로 실패 처리한다. 정상 분석의 최악 시간(Claude 재시도 포함 약 15분)보다 길게 잡았다 |
| 결과 단위와 권한 | 결과는 공고 단위라 모든 사용자에게 같은 결과가 보인다. 로그인한 사용자는 누구나 요청할 수 있다 |
| API 형태 | 상세 조회 API는 그대로 두고 분석 API를 따로 둔다 (아래 "API") |

### 기술 결정

| 결정 | 겉으로 드러나는 효과 |
|---|---|
| 분석 대상 파일은 작업을 만들 때 같은 트랜잭션에서 우선순위 순으로 기록한다. 받지 못한 파일도 기록된다 | 다운로드 중에도 화면에 대상 파일 목록이 보이고, 받지 못한 파일은 그 문서의 실패로 남는다 |
| 진행 중 작업 확인을 먼저 하고, 동시에 통과한 요청은 DB 제약(`uk_analysis_jobs_active_bid_notice`) 위반을 트랜잭션 밖에서 받아 409로 바꾼다 | 연타해도 작업은 하나, 나머지 요청은 "이미 분석 중입니다." |
| 다운로드와 AI Worker 호출은 커밋 뒤 이벤트 리스너가 분석 전용 스레드 풀에 넘긴다. 대기열이 꽉 차 거절되면 바로 실패로 기록한다 | 요청이 몰려도 "분석 중"에 갇히지 않는다 |
| Spring Boot의 실패 처리는 `status = 'PENDING'` 조건부 UPDATE다 | AI Worker 호출이 시간 초과됐어도 실제로 분석이 시작됐다면 덮어쓰지 않는다 |
| 1분마다 30분 넘은 대기·분석 중 작업을 실패로 바꾼다. AI Worker의 종료 처리도 `ANALYZING`일 때만 반영되므로 겹쳐도 먼저 커밋한 쪽만 적용된다 | 최대 약 31분 뒤 다시 요청할 수 있다 |
| AI Worker 주소와 대기 시간은 `app.ai-worker.*`, 정리 기준은 `app.analysis.*` 설정이다. 409는 "이미 대기 중이 아님"으로 보고 상태를 건드리지 않는다 | AI Worker가 꺼져 있으면 몇 초 뒤 "분석 서버에 연결하지 못했습니다." |

---

## API

```
POST /api/bids/{bidId}/analysis
  성공: { jobId, status: "PENDING" }
  거절: 404 없는 공고 / 409 "이미 분석 중입니다." / 409 "분석할 수 있는 첨부파일(PDF·HWP·HWPX)이 없습니다."

GET /api/bids/{bidId}/analysis
  {
    analyzable,                       // 분석할 첨부파일이 있는지
    latestJob: {                      // 가장 최근 요청, 없으면 null
      jobId, status, errorMessage, requestedAt, finishedAt,
      documents: [{ attachmentId, fileName, status, errorMessage, isTruncated }]  // 분석 전에는 status·isTruncated가 null
    },
    result: {                         // 가장 최근 성공 결과, 없으면 null
      jobId, analyzedAt, summary,
      qualificationRequirements | requiredDocuments | risks | checklist: [{ text, sourceAttachmentIds }]
    }
  }
```

`latestJob.jobId`와 `result.jobId`가 다르면 최근 요청은 실패했고 이전 결과를 보여주는 중이다.

---

## 시나리오

| 상황 | 요청 응답 | 최종 `latestJob` | `result` |
|---|---|---|---|
| 모두 받고 모두 성공 | 성공 | `COMPLETED` | 새 결과 |
| 일부 받지 못함 | 성공 | `PARTIAL`, 그 파일은 "첨부파일을 받지 못했습니다." | 새 결과 |
| 하나도 받지 못함 | 성공 | `FAILED` "분석에 성공한 문서가 없습니다." | 그대로 |
| 분석할 첨부파일 없음 | 409, 작업 없음 | 변화 없음 | 변화 없음 (`analyzable: false`) |
| 진행 중에 다시, 동시에 요청 | 첫 요청만 성공, 나머지 409 | 작업 하나 | 한 번만 갱신 |
| AI Worker 꺼짐 | 성공 | 몇 초 뒤 `FAILED` "분석 서버에 연결하지 못했습니다." | 그대로 |
| 호출 시간 초과, 실제로는 분석 시작 | 성공 | AI Worker가 끝낸 상태 | AI Worker 결과대로 |
| 다운로드 중 재시작, 분석 중 AI Worker 중단 | 성공 | 30분 뒤 `FAILED` "분석이 제한 시간 안에 끝나지 않았습니다." | 그대로 |
| 정리된 뒤 AI Worker가 늦게 끝남 | — | `FAILED` 유지 | 그대로 |
| 대기열 꽉 참 | 성공 | 바로 `FAILED` "요청이 많아 분석을 시작하지 못했습니다. 잠시 후 다시 시도해주세요." | 그대로 |
| 실패 뒤 다시 요청 | 성공 | 새 작업 | 성공하면 교체 |
| 없는 공고 | 404 | — | — |
| 분석한 적 없음 | — | `null` | `null` |

---

## Done Condition

- [x] 분석 요청 시 작업과 대상 파일이 한 트랜잭션으로 기록되고, 커밋 뒤 다운로드와 AI Worker 호출이 시작된다
- [x] 동시 요청에도 작업은 하나만 생기고 나머지는 409다
- [x] 분석할 첨부파일이 없거나 없는 공고면 작업을 만들지 않는다
- [x] AI Worker 연결 실패·준비 오류·대기열 거절은 대기 중인 작업만 실패로 바꾼다
- [x] 30분 넘은 대기·분석 중 작업만 시간 초과로 실패 처리된다
- [x] 조회 API가 최근 작업, 파일별 상태, 최근 성공 결과를 돌려준다
- [x] 로컬에서 실제 공고로 요청부터 결과 조회까지 확인하고, AI Worker가 꺼진 경우의 실패도 확인한다
- [x] Notion 03·05에 API 계약과 멈춘 작업 정리 방식이 반영된다
- [x] `./gradlew test`가 통과한다

---

## Out of Scope

- 화면 (`EPIC-03-analysis-frontend`)
- 상세 조회 API에 분석 결과 포함
- 분석 완료 신호와 적합도 재계산, 사용자별 요청 횟수 제한 (2차 이후)
- AI Worker 코드와 DB 스키마 변경

---

## 작업 항목

- [x] 설정(`AiWorkerProperties`, `AnalysisProperties`), 결과 코드, 분석 전용 스레드 풀
- [x] `AnalysisJobAttachment` 엔티티와 분석 레포지토리 (조건부 실패 처리 쿼리 포함)
- [x] `AttachmentPreparationService`는 고른 파일만 받도록 바꾸고 선별은 요청 단계로 옮김
- [x] 요청 흐름: `AnalysisRequestService` → `AnalysisJobCreator` → `AnalysisRequestedEventListener` → `AnalysisJobRunner` → `AiWorkerClient`
- [x] 실패 정리: `AnalysisJobFailureRecorder`, `AnalysisJobCleanupScheduler`
- [x] 조회: `AnalysisQueryService`, `AnalysisMapper`, 응답 DTO, `AnalysisController`
- [x] 단위·DataJpaTest·SpringBootTest·WebMvcTest·WireMock 테스트
- [x] `docs/dev-setup.md`, `docs/tasks/EPIC-03-plan.md` 갱신
- [x] 로컬 실제 확인
- [x] Notion 03·05 반영
