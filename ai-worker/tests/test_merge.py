import pytest

from app.analysis.merge import SucceededDocument, merge_results
from app.analysis.schemas import DocumentResult


def _document(attachment_id: int, priority: int, summary: str = "", **lists: list[str]) -> SucceededDocument:
    fields = ("qualification_requirements", "required_documents", "risks", "checklist")
    result = DocumentResult(summary=summary, **{f: lists.get(f, []) for f in fields})
    return SucceededDocument(attachment_id=attachment_id, priority=priority, result=result)


def test_merge_uses_summary_of_highest_priority_document():
    merged = merge_results([_document(20, 2, "과업지시서 요약"), _document(10, 1, "제안요청서 요약")])

    assert merged.summary == "제안요청서 요약"


def test_merge_combines_same_text_and_keeps_sources_in_priority_order():
    merged = merge_results(
        [
            _document(30, 3, required_documents=["사업자등록증", "제안서"]),
            _document(10, 1, required_documents=[" 사업자등록증 ", "법인 등기부등본"]),
        ]
    )

    assert merged.required_documents == [
        {"text": "사업자등록증", "sourceAttachmentIds": [10, 30]},
        {"text": "법인 등기부등본", "sourceAttachmentIds": [10]},
        {"text": "제안서", "sourceAttachmentIds": [30]},
    ]


def test_merge_keeps_differently_worded_items_and_drops_blank():
    merged = merge_results(
        [_document(10, 1, risks=["상주 인력 필요", "  "]), _document(20, 2, risks=["상주 인력 요구"])]
    )

    assert [item["text"] for item in merged.risks] == ["상주 인력 필요", "상주 인력 요구"]


def test_merge_same_text_twice_in_one_document_has_one_source():
    merged = merge_results([_document(10, 1, checklist=["면허 확인", "면허  확인"])])

    assert merged.checklist == [{"text": "면허 확인", "sourceAttachmentIds": [10]}]


def test_merge_without_documents_is_error():
    with pytest.raises(ValueError):
        merge_results([])
