from dataclasses import dataclass

from anthropic import Anthropic, transform_schema
from pydantic import ValidationError

from app.analysis.constants import EFFORT, MAX_OUTPUT_TOKENS, AnalysisFailure
from app.analysis.schemas import DocumentResult

# PROMPT_VERSION v1. 2026-12-19 모델 비교 실험에 쓴 프롬프트에 연락처 제외 규칙만 더했다.
SYSTEM_PROMPT = """당신은 공공 입찰 공고 문서를 읽고, 입찰을 검토하는 회사 담당자에게 필요한 정보를 정리합니다.
문서는 PDF·한글 파일에서 글자만 추출한 것이라 표의 칸 구분이 사라져 있을 수 있습니다. 앞뒤 문맥으로 표의 행과 열을 판단하세요.

항목:
- summary: 사업 내용, 규모(금액·기간), 핵심 조건을 3문장 이내로 요약
- qualification_requirements: 입찰 참가 자격 (면허·등록, 기업 규모, 지역 제한, 실적 등)
- required_documents: 입찰·제안 시 제출해야 하는 서류
- risks: 입찰자에게 부담이나 불이익이 될 수 있는 조건 (짧은 기간, 상주 인력, 과도한 지체상금, 제안 발표, 공동수급 불가 등)
- checklist: 담당자가 입찰 전에 확인하거나 준비할 일

규칙:
- 문서에 적힌 내용만 쓰세요. 문서에 없으면 빈 목록으로 두세요. 추측하지 마세요.
- 각 항목은 한 줄로, 문서의 구체적인 값(금액, 날짜, 면허 이름)을 살려 쓰세요.
- 담당자 이름, 전화번호, 이메일 같은 개인 연락처는 쓰지 마세요.
- 적합도 점수나 입찰 추천 여부는 판단하지 마세요."""  # noqa: E501

_OUTPUT_FORMAT = {"type": "json_schema", "schema": transform_schema(DocumentResult)}


@dataclass(frozen=True)
class ClaudeAnswer:
    """Claude 응답 한 건. 내용에 문제가 있으면 result 대신 failure가 채워진다."""

    model: str
    input_tokens: int
    output_tokens: int
    raw_text: str
    result: DocumentResult | None
    failure: AnalysisFailure | None


def ask_claude(client: Anthropic, model: str, text: str) -> ClaudeAnswer:
    """문서 하나를 분석한다. 응답을 받지 못하면 anthropic.APIError를 그대로 던진다 (과금된 사용량도 없다)."""
    response = client.messages.create(
        model=model,
        max_tokens=MAX_OUTPUT_TOKENS,
        system=SYSTEM_PROMPT,
        output_config={"effort": EFFORT, "format": _OUTPUT_FORMAT},
        messages=[{"role": "user", "content": f"<document>\n{text}\n</document>"}],
    )
    raw_text = "".join(block.text for block in response.content if block.type == "text")
    result: DocumentResult | None = None
    failure: AnalysisFailure | None = None
    # stop_reason을 먼저 본다. 거절이나 잘린 응답은 형식이 맞아 보여도 믿을 수 없다.
    if response.stop_reason == "refusal":
        failure = AnalysisFailure.CLAUDE_REFUSED
    elif response.stop_reason == "max_tokens":
        failure = AnalysisFailure.RESPONSE_TOO_LONG
    else:
        try:
            result = DocumentResult.model_validate_json(raw_text)
        except ValidationError:
            failure = AnalysisFailure.INVALID_RESPONSE
    return ClaudeAnswer(
        model=response.model,
        input_tokens=response.usage.input_tokens,
        output_tokens=response.usage.output_tokens,
        raw_text=raw_text,
        result=result,
        failure=failure,
    )
