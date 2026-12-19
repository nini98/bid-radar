from dataclasses import dataclass
from typing import Any

from app.analysis.schemas import DocumentResult

_LIST_FIELDS = ("qualification_requirements", "required_documents", "risks", "checklist")


@dataclass(frozen=True)
class SucceededDocument:
    attachment_id: int
    priority: int  # 1이 가장 중요한 문서
    result: DocumentResult


@dataclass(frozen=True)
class MergedResult:
    summary: str
    # 항목마다 {"text": 문장, "sourceAttachmentIds": [첨부파일 id, ...]}
    qualification_requirements: list[dict[str, Any]]
    required_documents: list[dict[str, Any]]
    risks: list[dict[str, Any]]
    checklist: list[dict[str, Any]]


def merge_results(documents: list[SucceededDocument]) -> MergedResult:
    """성공한 문서 결과를 공고 하나로 합친다 (docs/tasks/EPIC-03-llm-analysis.md 결정 3).

    요약은 우선순위가 가장 높은 문서의 것을 쓴다. 목록은 우선순위 순서로 이어 붙이고,
    공백만 다른 같은 문장은 하나로 묶어 출처를 모은다. 표현이 다른 중복은 그대로 둔다.
    """
    if not documents:
        raise ValueError("합칠 문서가 없습니다")
    ordered = sorted(documents, key=lambda d: d.priority)
    lists = {field: _merge_items(ordered, field) for field in _LIST_FIELDS}
    return MergedResult(summary=ordered[0].result.summary, **lists)


def _merge_items(documents: list[SucceededDocument], field: str) -> list[dict[str, Any]]:
    merged: dict[str, dict[str, Any]] = {}
    for document in documents:
        for text in getattr(document.result, field):
            key = " ".join(text.split())
            if not key:
                continue
            item = merged.setdefault(key, {"text": key, "sourceAttachmentIds": []})
            if document.attachment_id not in item["sourceAttachmentIds"]:
                item["sourceAttachmentIds"].append(document.attachment_id)
    return list(merged.values())
