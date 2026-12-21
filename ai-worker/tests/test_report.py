import pytest

from app.analysis.report import InvalidSourceError, to_stored_report
from app.analysis.schemas import AnalysisReport


def _item(title: str, *sources: int) -> dict:
    return {"title": title, "detail": "", "sources": list(sources)}


def _report(**fields) -> AnalysisReport:
    overview = {
        "title": "제목",
        "work": "하는 일",
        "amount": None,
        "period": None,
        "award_method": "최저가",
        "participation": None,
    }
    empty = {
        "overview": overview,
        "disqualifiers": [],
        "evaluation": {"technical_weight": None, "price_weight": None, "items": []},
        "schedule": [],
        "document_groups": [],
        "documents_note": None,
        "burdens": [],
        "questions": [],
        "construction_details": [],
    }
    return AnalysisReport.model_validate(empty | fields)


def test_only_burdens_are_limited_to_five():
    items = [_item(str(n), 1) for n in range(8)]

    stored = to_stored_report(
        _report(disqualifiers=items, burdens=items, questions=items, construction_details=items), [10]
    )

    assert [b["title"] for b in stored["burdens"]] == ["0", "1", "2", "3", "4"]
    assert len(stored["disqualifiers"]) == len(stored["questions"]) == len(stored["constructionDetails"]) == 8


def test_sources_become_attachment_ids_in_document_order_without_duplicates():
    stored = to_stored_report(_report(questions=[_item("q", 3, 1, 3)]), [30, 20, 10])

    assert stored["questions"][0]["sourceAttachmentIds"] == [30, 10]


def test_keys_are_camel_case():
    stored = to_stored_report(_report(), [10])

    assert stored["overview"]["awardMethod"] == "최저가"
    assert stored["documentsNote"] is None
    assert {"documentGroups", "constructionDetails"} <= stored.keys()


@pytest.mark.parametrize("source", [0, -1, 3])
def test_unknown_document_number_is_rejected(source):
    with pytest.raises(InvalidSourceError):
        to_stored_report(_report(disqualifiers=[_item("a", source)]), [10, 20])
