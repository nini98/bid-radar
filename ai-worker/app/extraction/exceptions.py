from enum import StrEnum


class ExtractionFailure(StrEnum):
    """텍스트를 추출하지 못한 이유. 값은 분석 결과의 오류 메시지로 쓴다."""

    UNSUPPORTED_FORMAT = "지원하지 않는 파일 형식입니다."
    PROTECTED = "암호가 걸렸거나 배포용으로 보호된 문서입니다."
    CORRUPTED = "파일이 손상되어 읽을 수 없습니다."
    NO_TEXT = "문서에서 글자를 찾을 수 없습니다. 스캔한 문서일 수 있습니다."
    TOO_LARGE = "압축을 푼 문서가 너무 큽니다."


class ExtractionError(Exception):
    def __init__(self, failure: ExtractionFailure):
        super().__init__(failure.value)
        self.failure = failure
