from typing import Any

from pydantic import BaseModel
from pydantic.alias_generators import to_camel

from app.analysis.schemas import AnalysisReport

MAX_BURDENS = 5


class InvalidSourceError(ValueError):
    """Claude가 준 적 없는 문서 번호를 출처로 적었다."""


def to_stored_report(report: AnalysisReport, attachment_ids: list[int]) -> dict[str, Any]:
    """Claude 응답을 bid_analyses.report에 저장할 JSON으로 바꾼다.

    문서 번호(1부터)는 attachment_ids의 순서와 같다. 출처를 첨부파일 id로 바꾸고 이름을 camelCase로 맞춘다.
    부담 조건만 중요한 순서로 5개까지 남기고, 나머지 목록은 자르지 않는다.
    """
    stored = _convert(report, attachment_ids)
    stored["burdens"] = stored["burdens"][:MAX_BURDENS]
    return stored


def _convert(value: Any, attachment_ids: list[int]) -> Any:
    if isinstance(value, BaseModel):
        converted: dict[str, Any] = {}
        for name in type(value).model_fields:
            field = getattr(value, name)
            if name == "sources":
                converted["sourceAttachmentIds"] = _to_attachment_ids(field, attachment_ids)
            else:
                converted[to_camel(name)] = _convert(field, attachment_ids)
        return converted
    if isinstance(value, list):
        return [_convert(item, attachment_ids) for item in value]
    return value


def _to_attachment_ids(sources: list[int], attachment_ids: list[int]) -> list[int]:
    numbers = sorted(set(sources))  # 문서 번호 순서가 우선순위 순서다
    if any(not 1 <= number <= len(attachment_ids) for number in numbers):
        raise InvalidSourceError(f"없는 문서 번호입니다: {sources}")
    return [attachment_ids[number - 1] for number in numbers]
