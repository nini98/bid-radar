from enum import StrEnum


class JobStatus(StrEnum):
    PENDING = "PENDING"
    ANALYZING = "ANALYZING"
    COMPLETED = "COMPLETED"
    PARTIAL = "PARTIAL"
    FAILED = "FAILED"


class DocumentStatus(StrEnum):
    SUCCESS = "SUCCESS"
    FAILED = "FAILED"


class AnalysisFailure(StrEnum):
    """문서나 작업을 분석하지 못한 이유. 값은 오류 메시지로 저장한다. 추출 실패는 ExtractionFailure를 쓴다."""

    NOT_DOWNLOADED = "첨부파일을 받지 못했습니다."
    FILE_UNREADABLE = "저장된 첨부파일을 읽을 수 없습니다."
    CLAUDE_UNAVAILABLE = "Claude API 호출에 실패했습니다."
    CLAUDE_REFUSED = "Claude가 문서 분석을 거절했습니다."
    RESPONSE_TOO_LONG = "Claude 응답이 너무 길어 잘렸습니다."
    INVALID_RESPONSE = "Claude 응답이 약속한 형식이 아닙니다."
    NO_TARGET = "분석할 첨부파일이 없습니다."
    ALL_DOCUMENTS_FAILED = "분석에 성공한 문서가 없습니다."
    UNEXPECTED = "분석 중 예상하지 못한 오류가 발생했습니다."


# 프롬프트를 바꾸면 올린다. 어느 프롬프트로 나온 결과인지 document_analyses에 남긴다.
PROMPT_VERSION = "v1"
# 실험에서 문서 하나의 응답은 사고 과정을 포함해 3,300토큰 이하였다. 넉넉히 둬서 잘리지 않게 한다.
MAX_OUTPUT_TOKENS = 16_000
# 문서 정리는 깊은 추론이 필요 없어 실험과 같은 medium을 쓴다.
EFFORT = "medium"
# 한 번의 Claude 호출이 이 시간보다 오래 걸리면 실패로 본다. SDK가 일시 오류를 최대 2번 재시도한다.
CLAUDE_TIMEOUT_SECONDS = 300
