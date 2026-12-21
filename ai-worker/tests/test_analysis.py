"""분석 요청부터 결과 저장까지 확인한다. Claude는 가짜로 바꾸고 DB는 실제 PostgreSQL을 쓴다."""

import json
import threading
from collections.abc import Callable
from dataclasses import replace
from decimal import Decimal
from pathlib import Path

import anthropic
import httpx2
import pytest
from anthropic.types import Message
from sqlalchemy.orm import Session

from app.analysis import service
from app.analysis.constants import PROMPT_VERSION, AnalysisFailure
from app.analysis.dependencies import get_analysis_context
from app.config import get_settings
from app.exceptions import ApiException
from app.extraction.exceptions import ExtractionFailure
from app.main import app

_MODEL = "claude-opus-5-5"


def _pdf(text: str) -> bytes:
    """글자가 든 최소 PDF. 추출은 공백을 뺀 50자 이상이어야 성공한다."""
    stream = f"BT /F1 12 Tf 20 100 Td ({text}) Tj ET"
    return (
        "%PDF-1.4\n"
        "1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
        "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
        "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 4000 200]/Contents 4 0 R"
        "/Resources<</Font<</F1 5 0 R>>>>>>endobj\n"
        f"4 0 obj<</Length {len(stream)}>>stream\n{stream}\nendstream endobj\n"
        "5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\n"
        "trailer<</Root 1 0 R/Size 6>>\n%%EOF"
    ).encode("ascii")


def _document(marker: str) -> bytes:
    return _pdf(f"{marker} bid notice body text for analysis test " * 3)


def _message(
    result: dict | str, stop_reason: str = "end_turn", input_tokens: int = 1000, output_tokens: int = 200
) -> Message:
    text = result if isinstance(result, str) else json.dumps(result, ensure_ascii=False)
    return Message.model_validate(
        {
            "id": "msg_test",
            "type": "message",
            "role": "assistant",
            "model": _MODEL,
            "content": [{"type": "text", "text": text}],
            "stop_reason": stop_reason,
            "stop_sequence": None,
            "usage": {"input_tokens": input_tokens, "output_tokens": output_tokens},
        }
    )


def _item(title: str, *sources: int, detail: str = "") -> dict:
    return {"title": title, "detail": detail, "sources": list(sources or (1,))}


def _report(title: str, **fields) -> dict:
    """Claude가 돌려주는 결과. 지정하지 않은 항목은 비어 있다."""
    return {
        "overview": {
            "title": title,
            "work": "work description",
            "amount": None,
            "period": None,
            "award_method": None,
            "participation": None,
        },
        "disqualifiers": [],
        "evaluation": {"technical_weight": None, "price_weight": None, "items": []},
        "schedule": [],
        "document_groups": [],
        "documents_note": None,
        "burdens": [],
        "questions": [],
        "construction_details": [],
        **fields,
    }


def _connection_error() -> anthropic.APIConnectionError:
    return anthropic.APIConnectionError(
        request=httpx2.Request("POST", "https://api.anthropic.com/v1/messages")
    )


class FakeClaude:
    """문서 본문에 든 표식으로 돌려줄 응답을 고른다. 호출된 본문을 기록한다."""

    def __init__(self) -> None:
        self.answers: dict[str, Message | Exception | Callable[[], Message]] = {}
        self.calls: list[str] = []
        self.messages = self

    def create(self, **kwargs) -> Message:
        text = kwargs["messages"][0]["content"]
        self.calls.append(text)
        for marker, answer in self.answers.items():
            if marker in text:
                if isinstance(answer, Exception):
                    raise answer
                return answer() if callable(answer) else answer
        raise AssertionError(f"준비하지 않은 문서입니다: {text[:80]}")


@pytest.fixture
def claude(client, monkeypatch) -> FakeClaude:
    fake = FakeClaude()
    settings = get_settings()
    context = service.AnalysisContext(
        engine=app.state.engine,
        client=fake,
        model=_MODEL,
        input_usd_per_mtok=settings.anthropic_input_usd_per_mtok,
        output_usd_per_mtok=settings.anthropic_output_usd_per_mtok,
        storage_root=settings.attachment_storage_root,
        max_document_chars=settings.max_document_chars,
    )
    fake.context = context
    monkeypatch.setitem(app.dependency_overrides, get_analysis_context, lambda: fake.context)
    return fake


class Fixture:
    """Spring Boot가 만드는 공고, 첨부파일, 분석 작업, 대상 파일 표를 준비한다."""

    def __init__(self, conn) -> None:
        self.conn = conn
        self.notice_id = self._scalar(
            "INSERT INTO bid_notices"
            " (external_notice_id, source, title, status, collected_at, created_at, updated_at)"
            " VALUES ('T-ANALYSIS', 'G2B', '분석 테스트 공고', 'OPEN', now(), now(), now()) RETURNING id"
        )
        self.storage_root = get_settings().attachment_storage_root

    def _scalar(self, sql: str, params: tuple = ()):
        return self.conn.execute(sql, params).fetchone()[0]

    def attachment(self, content: bytes | None, file_name: str = "문서.pdf") -> int:
        """content가 None이면 받지 못한 파일이다."""
        attachment_id = self._scalar(
            "INSERT INTO bid_attachments (bid_notice_id, file_name, is_downloaded, created_at, updated_at)"
            " VALUES (%s, %s, %s, now(), now()) RETURNING id",
            (self.notice_id, file_name, content is not None),
        )
        if content is not None:
            path = f"{self.notice_id}/{attachment_id}.pdf"
            target = Path(self.storage_root) / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
            self.conn.execute(
                "UPDATE bid_attachments SET storage_path = %s WHERE id = %s", (path, attachment_id)
            )
        return attachment_id

    def job(self, attachment_ids: list[int], status: str = "PENDING") -> int:
        job_id = self._scalar(
            "INSERT INTO analysis_jobs (bid_notice_id, status, created_at, updated_at)"
            " VALUES (%s, %s, now(), now()) RETURNING id",
            (self.notice_id, status),
        )
        for priority, attachment_id in enumerate(attachment_ids, start=1):
            self.conn.execute(
                "INSERT INTO analysis_job_attachments"
                " (analysis_job_id, bid_attachment_id, priority, created_at) VALUES (%s, %s, %s, now())",
                (job_id, attachment_id, priority),
            )
        self.conn.commit()
        return job_id

    def previous_result(self, title: str) -> int:
        """이전에 성공한 분석 결과를 만든다."""
        job_id = self.job([], status="COMPLETED")
        self.conn.execute(
            "INSERT INTO bid_analyses (bid_notice_id, analysis_job_id, report, analyzed_at, created_at,"
            " updated_at) VALUES (%s, %s, %s::jsonb, now(), now(), now())",
            (self.notice_id, job_id, json.dumps({"overview": {"title": title}})),
        )
        self.conn.commit()
        return job_id

    def outdated_result(self) -> int:
        """예전 방식(문서별 요약)으로 만든 결과를 만든다."""
        job_id = self.job([], status="COMPLETED")
        self.conn.execute(
            "INSERT INTO bid_analyses (bid_notice_id, analysis_job_id, summary, qualification_requirements,"
            " required_documents, risks, checklist, analyzed_at, created_at, updated_at)"
            " VALUES (%s, %s, '예전 요약', '[]', '[]', '[]', '[]', now(), now(), now())",
            (self.notice_id, job_id),
        )
        self.conn.commit()
        return job_id

    def row(self, sql: str, params: tuple = ()) -> dict | None:
        self.conn.commit()  # 새 스냅샷에서 읽는다
        cursor = self.conn.execute(sql, params)
        values = cursor.fetchone()
        return (
            None if values is None else dict(zip([c.name for c in cursor.description], values, strict=True))
        )

    def rows(self, sql: str, params: tuple = ()) -> list[dict]:
        self.conn.commit()
        cursor = self.conn.execute(sql, params)
        names = [c.name for c in cursor.description]
        return [dict(zip(names, values, strict=True)) for values in cursor.fetchall()]

    def job_row(self, job_id: int) -> dict:
        return self.row("SELECT * FROM analysis_jobs WHERE id = %s", (job_id,))

    def documents(self, job_id: int) -> list[dict]:
        return self.rows(
            "SELECT d.* FROM document_analyses d JOIN analysis_job_attachments t"
            " ON t.analysis_job_id = d.analysis_job_id AND t.bid_attachment_id = d.bid_attachment_id"
            " WHERE d.analysis_job_id = %s ORDER BY t.priority",
            (job_id,),
        )

    def bid_analysis(self) -> dict | None:
        return self.row("SELECT * FROM bid_analyses WHERE bid_notice_id = %s", (self.notice_id,))

    def cleanup(self) -> None:
        self.conn.rollback()
        for sql in [
            "DELETE FROM bid_analyses WHERE bid_notice_id = %s",
            "DELETE FROM document_analyses WHERE analysis_job_id IN"
            " (SELECT id FROM analysis_jobs WHERE bid_notice_id = %s)",
            "DELETE FROM analysis_job_attachments WHERE analysis_job_id IN"
            " (SELECT id FROM analysis_jobs WHERE bid_notice_id = %s)",
            "DELETE FROM analysis_jobs WHERE bid_notice_id = %s",
            "DELETE FROM bid_attachments WHERE bid_notice_id = %s",
            "DELETE FROM bid_notices WHERE id = %s",
        ]:
            self.conn.execute(sql, (self.notice_id,))
        self.conn.commit()


@pytest.fixture
def data(admin_conn):
    fixture = Fixture(admin_conn)
    yield fixture
    fixture.cleanup()


def _analyze(client, job_id: int):
    # TestClient는 백그라운드 작업이 끝난 뒤에 응답을 돌려준다
    return client.post("/analyze", json={"jobId": job_id})


def test_analyze_reads_all_documents_in_one_call_and_saves_report(client, claude, data):
    rfp = data.attachment(_document("DOC-RFP"), "제안요청서.pdf")
    notice = data.attachment(_document("DOC-NOTICE"), "공고문.pdf")
    data.attachment(None, "입찰서 양식.hwp")  # 분석 대상이 아닌 첨부
    job_id = data.job([rfp, notice])
    claude.answers["DOC-RFP"] = _message(
        _report(
            "server purchase",
            disqualifiers=[_item("small business", 2, 1), _item("SW registration", 2, detail="by 1/7")],
            evaluation={"technical_weight": 80, "price_weight": 20, "items": [_item("85% cut", 1)]},
            schedule=[{"when": "1/8 10:00", "title": "deadline", "detail": "", "sources": [2]}],
            document_groups=[{"stage": "bid", "documents": ["proposal", "price"], "sources": [1, 2]}],
        ),
        input_tokens=4000,
        output_tokens=800,
    )

    response = _analyze(client, job_id)

    assert response.status_code == 200
    assert response.json() == {"header": {"resultCode": "200", "resultMessage": "성공"}, "data": None}
    [prompt] = claude.calls  # 문서가 둘이어도 한 번만 호출한다
    assert '<document number="1" file_name="제안요청서.pdf">' in prompt
    assert '<document number="2" file_name="공고문.pdf">' in prompt
    assert "DOC-NOTICE" in prompt
    assert "<other_files>\n입찰서 양식.hwp\n</other_files>" in prompt
    assert "<unread_files>" not in prompt
    job = data.job_row(job_id)
    assert job["status"] == "COMPLETED"
    assert job["error_message"] is None
    assert (job["input_tokens"], job["output_tokens"]) == (4000, 800)
    assert job["cost_usd"] == Decimal("0.032000")  # (4000 x $4 + 800 x $20) / 1M
    assert (job["model"], job["prompt_version"], job["raw_response"]) == (_MODEL, PROMPT_VERSION, None)
    assert job["started_at"] is not None and job["finished_at"] is not None
    assert [d["status"] for d in data.documents(job_id)] == ["SUCCESS", "SUCCESS"]
    result = data.bid_analysis()
    assert result["analysis_job_id"] == job_id
    report = result["report"]
    assert report["overview"]["title"] == "server purchase"
    assert report["disqualifiers"] == [
        {"title": "small business", "detail": "", "sourceAttachmentIds": [rfp, notice]},
        {"title": "SW registration", "detail": "by 1/7", "sourceAttachmentIds": [notice]},
    ]
    assert report["evaluation"]["technicalWeight"] == 80
    assert report["schedule"][0] == {
        "when": "1/8 10:00",
        "title": "deadline",
        "detail": "",
        "sourceAttachmentIds": [notice],
    }
    assert report["documentGroups"] == [
        {"stage": "bid", "documents": ["proposal", "price"], "sourceAttachmentIds": [rfp, notice]}
    ]


def test_analyze_some_documents_unreadable_saves_partial_report_from_the_rest(client, claude, data):
    not_downloaded = data.attachment(None, "공고문.pdf")
    unsupported = data.attachment(b"plain text, not a document format" * 5, "과업지시서.hwp")
    succeeded = data.attachment(_document("DOC-OK"))
    job_id = data.job([not_downloaded, unsupported, succeeded])
    claude.answers["DOC-OK"] = _message(_report("ok", disqualifiers=[_item("license", 1)]))

    _analyze(client, job_id)

    assert data.job_row(job_id)["status"] == "PARTIAL"
    assert [(d["status"], d["error_message"]) for d in data.documents(job_id)] == [
        ("FAILED", AnalysisFailure.NOT_DOWNLOADED),
        ("FAILED", ExtractionFailure.UNSUPPORTED_FORMAT),
        ("SUCCESS", None),
    ]
    assert "<unread_files>\n공고문.pdf\n과업지시서.hwp\n</unread_files>" in claude.calls[0]
    # 문서 번호 1은 첫 번째 대상이 아니라 읽은 문서 중 첫 번째다
    assert data.bid_analysis()["report"]["disqualifiers"][0]["sourceAttachmentIds"] == [succeeded]


def test_analyze_all_documents_unreadable_fails_without_calling_claude(client, claude, data):
    previous_job = data.previous_result("previous")
    job_id = data.job([data.attachment(None), data.attachment(b"not a document" * 10)])

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert (job["status"], job["error_message"]) == ("FAILED", AnalysisFailure.ALL_DOCUMENTS_FAILED)
    assert job["cost_usd"] == Decimal("0")
    assert job["model"] is None
    assert claude.calls == []
    assert data.bid_analysis()["analysis_job_id"] == previous_job


@pytest.mark.parametrize(
    ("answer", "failure"),
    [
        (_message("", stop_reason="refusal"), AnalysisFailure.CLAUDE_REFUSED),
        (_message('{"overview": {"ti', stop_reason="max_tokens"), AnalysisFailure.RESPONSE_TOO_LONG),
        (_message('{"overview": null}'), AnalysisFailure.INVALID_RESPONSE),
        (
            _message(_report("no source", burdens=[{"title": "a", "detail": "", "sources": []}])),
            AnalysisFailure.INVALID_RESPONSE,
        ),
        (_message(_report("unknown source", burdens=[_item("a", 2)])), AnalysisFailure.INVALID_SOURCE),
        (_message(_report("zero source", burdens=[_item("a", 0)])), AnalysisFailure.INVALID_SOURCE),
    ],
)
def test_analyze_unusable_answer_keeps_previous_result_and_records_usage(
    client, claude, data, answer, failure
):
    previous_job = data.previous_result("previous")
    job_id = data.job([data.attachment(_document("DOC-BAD"))])
    claude.answers["DOC-BAD"] = answer

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert (job["status"], job["error_message"]) == ("FAILED", failure)
    assert (job["input_tokens"], job["output_tokens"]) == (1000, 200)  # 실패해도 사용량은 남는다
    assert job["raw_response"] == "".join(block.text for block in answer.content)
    assert [d["status"] for d in data.documents(job_id)] == ["SUCCESS"]  # 파일은 읽었다
    result = data.bid_analysis()
    assert (result["analysis_job_id"], result["report"]["overview"]["title"]) == (previous_job, "previous")


def test_analyze_claude_unavailable_fails_and_keeps_previous_result(client, claude, data):
    previous_job = data.previous_result("previous")
    job_id = data.job([data.attachment(_document("DOC-API-ERROR"))])
    claude.answers["DOC-API-ERROR"] = _connection_error()

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert (job["status"], job["error_message"]) == ("FAILED", AnalysisFailure.CLAUDE_UNAVAILABLE)
    assert job["cost_usd"] == Decimal("0")
    assert data.bid_analysis()["analysis_job_id"] == previous_job


@pytest.mark.parametrize("outdated", [False, True])
def test_analyze_again_replaces_previous_result(client, claude, data, outdated):
    if outdated:
        data.outdated_result()
    else:
        data.previous_result("previous")
    job_id = data.job([data.attachment(_document("DOC-NEW"))])
    claude.answers["DOC-NEW"] = _message(_report("new"))

    _analyze(client, job_id)

    [result] = data.rows("SELECT * FROM bid_analyses WHERE bid_notice_id = %s", (data.notice_id,))
    assert (result["analysis_job_id"], result["report"]["overview"]["title"]) == (job_id, "new")


def test_analyze_failure_leaves_outdated_result_untouched(client, claude, data):
    outdated_job = data.outdated_result()
    job_id = data.job([data.attachment(_document("DOC-API-ERROR"))])
    claude.answers["DOC-API-ERROR"] = _connection_error()

    _analyze(client, job_id)

    result = data.bid_analysis()
    assert (result["analysis_job_id"], result["summary"], result["report"]) == (
        outdated_job,
        "예전 요약",
        None,
    )


def test_analyze_superseded_attachments_are_not_listed_as_other_files(client, claude, data):
    old = data.attachment(None, "이전 차수.pdf")
    data.conn.execute("UPDATE bid_attachments SET superseded = TRUE WHERE id = %s", (old,))
    job_id = data.job([data.attachment(_document("DOC-CURRENT"))])
    claude.answers["DOC-CURRENT"] = _message(_report("current"))

    _analyze(client, job_id)

    assert "<other_files>" not in claude.calls[0]


def test_analyze_without_targets_fails(client, claude, data):
    job_id = data.job([])

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert (job["status"], job["error_message"]) == ("FAILED", AnalysisFailure.NO_TARGET)
    assert job["cost_usd"] == Decimal("0")
    assert claude.calls == []


def test_analyze_long_document_is_marked_truncated(client, claude, data):
    claude.context = replace(claude.context, max_document_chars=60)
    attachment = data.attachment(_document("DOC-LONG"))
    job_id = data.job([attachment])
    claude.answers["DOC-LONG"] = _message(_report("long summary"))

    _analyze(client, job_id)

    assert len(claude.calls[0]) < 150  # 상한까지만 보냈다
    [document] = data.documents(job_id)
    assert (document["status"], document["is_truncated"]) == ("SUCCESS", True)


def test_analyze_path_outside_storage_is_not_read(client, claude, data):
    attachment = data.attachment(_document("DOC-OUTSIDE"))
    data.conn.execute(
        "UPDATE bid_attachments SET storage_path = '../../etc/passwd' WHERE id = %s", (attachment,)
    )
    job_id = data.job([attachment])

    _analyze(client, job_id)

    [document] = data.documents(job_id)
    assert document["error_message"] == AnalysisFailure.FILE_UNREADABLE
    assert claude.calls == []


def test_analyze_same_job_twice_calls_claude_once(client, claude, data):
    attachment = data.attachment(_document("DOC-ONCE"))
    job_id = data.job([attachment])
    claude.answers["DOC-ONCE"] = _message(_report("once"))

    first = _analyze(client, job_id)
    second = _analyze(client, job_id)

    assert first.status_code == 200
    assert second.status_code == 409
    assert second.json()["header"]["resultCode"] == "409"
    assert len(claude.calls) == 1
    assert len(data.documents(job_id)) == 1


def test_start_analysis_concurrent_requests_only_one_starts(client, data):
    job_id = data.job([])
    barrier = threading.Barrier(5)
    started: list[int] = []
    rejected: list[str] = []

    def start() -> None:
        with Session(app.state.engine) as db:
            barrier.wait()
            try:
                service.start_analysis(db, job_id)
                started.append(job_id)
            except ApiException as e:
                rejected.append(e.result_code.code)

    threads = [threading.Thread(target=start) for _ in range(5)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()

    assert len(started) == 1
    assert rejected == ["409"] * 4
    assert data.job_row(job_id)["status"] == "ANALYZING"


@pytest.mark.parametrize(
    ("status", "expected"),
    [("COMPLETED", "409"), ("FAILED", "409"), ("ANALYZING", "409")],
)
def test_analyze_job_not_pending_is_rejected_without_change(client, claude, data, status, expected):
    job_id = data.job([], status=status)

    response = _analyze(client, job_id)

    assert response.status_code == int(expected)
    assert data.job_row(job_id)["status"] == status
    assert claude.calls == []


def test_analyze_unknown_job_returns_404(client, claude):
    response = _analyze(client, 999_999_999)

    assert response.status_code == 404
    assert response.json()["header"]["resultMessage"] == "분석 작업을 찾을 수 없습니다."


def test_analyze_invalid_job_id_returns_422(client, claude):
    response = client.post("/analyze", json={"jobId": 0})

    assert response.status_code == 422


def test_analyze_job_cleaned_up_meanwhile_is_not_overwritten(client, claude, data):
    previous_job = data.previous_result("previous summary")
    attachment = data.attachment(_document("DOC-SLOW"))
    job_id = data.job([attachment])

    def answer_after_cleanup() -> Message:
        # 분석하는 동안 Spring Boot가 멈춘 작업으로 보고 실패 처리했다
        data.conn.execute("UPDATE analysis_jobs SET status = 'FAILED' WHERE id = %s", (job_id,))
        data.conn.commit()
        return _message(_report("late summary"))

    claude.answers["DOC-SLOW"] = answer_after_cleanup

    _analyze(client, job_id)

    assert data.job_row(job_id)["status"] == "FAILED"
    assert data.documents(job_id) == []
    assert data.bid_analysis()["analysis_job_id"] == previous_job


def test_analyze_unexpected_error_marks_failed_and_records_usage(client, claude, data, monkeypatch):
    attachment = data.attachment(_document("DOC-BOOM"))
    job_id = data.job([attachment])
    claude.answers["DOC-BOOM"] = _message(_report("summary"))

    def fail(report, attachment_ids):
        raise RuntimeError("의도한 실패")

    monkeypatch.setattr(service, "to_stored_report", fail)

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert (job["status"], job["error_message"]) == ("FAILED", AnalysisFailure.UNEXPECTED)
    assert job["input_tokens"] == 1000  # 오류 전에 쓴 사용량도 남는다
    assert data.documents(job_id) == []  # 파일별 기록은 저장되지 않았다
    assert data.bid_analysis() is None


def test_analyze_unresolvable_path_fails_only_that_document(client, claude, data):
    looped = data.attachment(None)
    loop_dir = Path(data.storage_root) / str(data.notice_id)
    loop_dir.mkdir(parents=True, exist_ok=True)
    (loop_dir / "loop-a").symlink_to(loop_dir / "loop-b")
    (loop_dir / "loop-b").symlink_to(loop_dir / "loop-a")
    data.conn.execute(
        "UPDATE bid_attachments SET storage_path = %s, is_downloaded = true WHERE id = %s",
        (f"{data.notice_id}/loop-a", looped),
    )
    succeeded = data.attachment(_document("DOC-BESIDE-LOOP"))
    job_id = data.job([looped, succeeded])
    claude.answers["DOC-BESIDE-LOOP"] = _message(_report("ok summary"))

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert job["status"] == "PARTIAL"
    assert job["input_tokens"] == 1000
    assert [(d["status"], d["error_message"]) for d in data.documents(job_id)] == [
        ("FAILED", AnalysisFailure.FILE_UNREADABLE),
        ("SUCCESS", None),
    ]


def test_analyze_unexpected_document_error_fails_only_that_document(client, claude, data, monkeypatch):
    broken = data.attachment(_document("DOC-BROKEN"))
    succeeded = data.attachment(_document("DOC-BESIDE-BROKEN"))
    job_id = data.job([broken, succeeded])
    claude.answers["DOC-BESIDE-BROKEN"] = _message(_report("ok summary"))
    original = service.extract_text

    def extract_text(path, max_chars):
        if path.stem == str(broken):
            raise ValueError("의도한 실패")
        return original(path, max_chars)

    monkeypatch.setattr(service, "extract_text", extract_text)

    _analyze(client, job_id)

    job = data.job_row(job_id)
    assert job["status"] == "PARTIAL"
    assert [(d["status"], d["error_message"]) for d in data.documents(job_id)] == [
        ("FAILED", AnalysisFailure.UNEXPECTED),
        ("SUCCESS", None),
    ]
    assert data.bid_analysis()["report"]["overview"]["title"] == "ok summary"
