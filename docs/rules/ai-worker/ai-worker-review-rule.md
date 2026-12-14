# AI Worker Review Rule

AI Worker 코드 완료 후 점검 기준이다. 적용 범위는 `ai-worker-rule.md` §1을 따른다.

> AI Worker 업무 규칙(분석 흐름, Chunk, 재시도)이 추가되면 그 점검 항목도 이 문서에 추가한다.

---

## 1. FastAPI 기술 점검

`docs/rules/fastapi/fastapi-review-rule.md` 중 아래 섹션을 점검한다.

- 적용: 1(구조), 2(응답과 예외), 3(스키마), 4(의존성, 로그인·권한 항목 제외), 5(DB), 7(설정), 8(로그), 10(테스트, 로그인 관련 항목 제외)
- 제외: 6(보안), 9(스케줄러)

---

## 2. 아키텍처 금지 사항

AI Worker 아키텍처 금지 사항(허용 범위 밖 DB 쓰기, 스키마 변경, 점수 계산)은 AGENTS.md의 "AI Worker 리뷰 기준"을 함께 따른다.
