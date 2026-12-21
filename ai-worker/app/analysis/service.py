import logging
from dataclasses import dataclass, field
from decimal import Decimal
from pathlib import Path
from typing import Any

import anthropic
from sqlalchemy import Engine, func
from sqlalchemy.orm import Session

from app.analysis import crud
from app.analysis.claude import ClaudeAnswer, DocumentText, ask_claude
from app.analysis.constants import PROMPT_VERSION, AnalysisFailure, DocumentStatus, JobStatus
from app.analysis.models import BidAnalysis, DocumentAnalysis
from app.analysis.report import InvalidSourceError, to_stored_report
from app.exceptions import ApiException
from app.extraction.exceptions import ExtractionError
from app.extraction.service import extract_text
from app.schemas import ResultCode

logger = logging.getLogger(__name__)

_MTOK = Decimal(1_000_000)
_COST_PLACES = Decimal("0.000001")  # analysis_jobs.cost_usd NUMERIC(10, 6)


@dataclass(frozen=True)
class AnalysisContext:
    """분석 실행에 필요한 자원과 설정값. 요청이 끝난 뒤 백그라운드에서 쓰므로 요청의 DB 세션은 담지 않는다."""

    engine: Engine
    client: anthropic.Anthropic
    model: str
    input_usd_per_mtok: Decimal
    output_usd_per_mtok: Decimal
    storage_root: Path
    max_document_chars: int


@dataclass(frozen=True)
class _Target:
    attachment_id: int
    file_name: str
    storage_path: str | None  # 받지 못한 파일은 None


@dataclass(frozen=True)
class _JobInput:
    notice_id: int
    targets: list[_Target]  # 우선순위 순
    other_file_names: list[str]  # 공고에 첨부됐지만 이번 분석 대상이 아닌 파일


@dataclass(frozen=True)
class _Document:
    """대상 파일을 읽은 결과. 읽지 못했으면 text 대신 failure가 채워진다."""

    target: _Target
    text: str | None = None
    is_truncated: bool = False
    failure: str | None = None


@dataclass(frozen=True)
class _Outcome:
    """작업 하나의 결과. report가 없으면 실패다."""

    documents: list[_Document] = field(default_factory=list)
    answer: ClaudeAnswer | None = None  # Claude를 호출했으면 실패해도 남는다 (사용량 기록)
    report: dict[str, Any] | None = None
    failure: str | None = None


def start_analysis(db: Session, job_id: int) -> None:
    """대기 중인 작업을 분석 중으로 바꾼다. 이 호출이 성공한 요청만 분석을 실행한다."""
    if crud.update_job_to_analyzing(db, job_id) == 0:
        if not crud.exists_job_by_id(db, job_id):
            raise ApiException(ResultCode.ANALYSIS_JOB_NOT_FOUND)
        raise ApiException(ResultCode.ANALYSIS_JOB_NOT_PENDING)
    db.commit()


def run_analysis(context: AnalysisContext, job_id: int) -> None:
    """분석 중인 작업을 끝까지 처리한다. 백그라운드에서 실행되므로 예외를 밖으로 던지지 않는다."""
    answer: ClaudeAnswer | None = None
    try:
        job = _load_job(context.engine, job_id)
        documents = [_read_document_isolated(context, target) for target in job.targets]
        failure = _reading_failure(documents)
        if failure is None:
            try:
                answer = _ask(context, documents, job.other_file_names)
            except anthropic.APIError as e:
                logger.warning("분석 작업 %d: Claude API 오류: %s", job_id, e)
                failure = AnalysisFailure.CLAUDE_UNAVAILABLE
        outcome = _Outcome(documents, failure=failure) if answer is None else _to_outcome(documents, answer)
        _save_result(context, job_id, job.notice_id, outcome)
    except Exception:
        logger.exception("분석 작업 %d 처리 중 오류", job_id)
        _mark_failed(context, job_id, answer)


def _load_job(engine: Engine, job_id: int) -> _JobInput:
    with Session(engine) as db:
        job = crud.select_job_by_id(db, job_id)
        if job is None:
            raise LookupError(f"분석 작업이 없습니다: {job_id}")
        targets = [
            _Target(
                attachment_id=attachment.id,
                file_name=attachment.file_name,
                storage_path=attachment.storage_path if attachment.is_downloaded else None,
            )
            for _, attachment in crud.select_targets_by_job_id(db, job_id)
        ]
        target_ids = {target.attachment_id for target in targets}
        attachments = crud.select_current_attachments_by_notice_id(db, job.bid_notice_id)
        return _JobInput(
            notice_id=job.bid_notice_id,
            targets=targets,
            other_file_names=[a.file_name for a in attachments if a.id not in target_ids],
        )


def _read_document_isolated(context: AnalysisContext, target: _Target) -> _Document:
    """예상하지 못한 오류도 이 문서의 실패로 남겨, 나머지 문서로 분석을 이어 간다."""
    try:
        return _read_document(context, target)
    except Exception:
        logger.exception("첨부파일 %d을 읽는 중 예상하지 못한 오류", target.attachment_id)
        return _Document(target, failure=AnalysisFailure.UNEXPECTED)


def _read_document(context: AnalysisContext, target: _Target) -> _Document:
    if target.storage_path is None:
        return _Document(target, failure=AnalysisFailure.NOT_DOWNLOADED)
    try:
        path = _resolve_attachment_path(context.storage_root, target.storage_path)
        if path is None:
            return _Document(target, failure=AnalysisFailure.FILE_UNREADABLE)
        extracted = extract_text(path, context.max_document_chars)
    except ExtractionError as e:
        return _Document(target, failure=e.failure.value)
    except (OSError, RuntimeError) as e:  # 3.12의 resolve()는 순환 링크에 RuntimeError를 낸다
        logger.warning("첨부파일 %d을 읽지 못했습니다: %s", target.attachment_id, e)
        return _Document(target, failure=AnalysisFailure.FILE_UNREADABLE)
    return _Document(target, text=extracted.text, is_truncated=extracted.is_truncated)


def _resolve_attachment_path(storage_root: Path, storage_path: str) -> Path | None:
    """저장 폴더 밖을 가리키는 경로는 읽지 않는다."""
    root = storage_root.resolve()
    path = (root / storage_path).resolve()
    return path if path.is_relative_to(root) else None


def _reading_failure(documents: list[_Document]) -> AnalysisFailure | None:
    """읽은 문서가 하나도 없으면 Claude를 호출하지 않고 끝낸다."""
    if not documents:
        return AnalysisFailure.NO_TARGET
    if all(document.text is None for document in documents):
        return AnalysisFailure.ALL_DOCUMENTS_FAILED
    return None


def _ask(context: AnalysisContext, documents: list[_Document], other_file_names: list[str]) -> ClaudeAnswer:
    return ask_claude(
        context.client,
        context.model,
        [DocumentText(d.target.file_name, d.text) for d in documents if d.text is not None],
        [d.target.file_name for d in documents if d.text is None],
        other_file_names,
    )


def _to_outcome(documents: list[_Document], answer: ClaudeAnswer) -> _Outcome:
    if answer.report is None:
        return _Outcome(documents, answer, failure=answer.failure)
    # Claude에 준 문서 번호와 같은 순서다 (_ask)
    attachment_ids = [d.target.attachment_id for d in documents if d.text is not None]
    try:
        return _Outcome(documents, answer, report=to_stored_report(answer.report, attachment_ids))
    except InvalidSourceError as e:
        logger.warning("분석 결과의 출처가 잘못됐습니다: %s", e)
        return _Outcome(documents, answer, failure=AnalysisFailure.INVALID_SOURCE)


def _save_result(context: AnalysisContext, job_id: int, notice_id: int, outcome: _Outcome) -> None:
    """파일별 기록, 공고 결과, 작업 상태를 한 트랜잭션으로 저장한다. 실패하면 이전 결과를 지킨다."""
    read_count = sum(document.text is not None for document in outcome.documents)
    if outcome.report is None:
        status = JobStatus.FAILED
    elif read_count < len(outcome.documents):
        status = JobStatus.PARTIAL
    else:
        status = JobStatus.COMPLETED
    usage = _usage(context, outcome.answer)
    # 실패 원인을 확인할 수 있게 Claude의 원래 응답을 남긴다.
    raw_response = outcome.answer.raw_text if outcome.report is None and outcome.answer else None

    with Session(context.engine) as db:
        finished = crud.update_job_to_finished(db, job_id, status, outcome.failure, usage, raw_response)
        if finished == 0:
            # 분석하는 동안 Spring Boot가 멈춘 작업으로 정리했다. 늦게 끝난 결과로 덮어쓰지 않는다.
            logger.warning("분석 작업 %d가 더 이상 분석 중이 아니라 결과를 저장하지 않습니다", job_id)
            return
        for document in outcome.documents:
            crud.insert_document_analysis(db, _to_document_analysis(job_id, document))
        if outcome.report is not None:
            _replace_bid_analysis(db, job_id, notice_id, outcome.report)
        db.commit()

    logger.info(
        "분석 작업 %d 종료: %s (문서 %d개 중 %d개 읽음, 토큰 %d/%d, $%s)",
        job_id,
        status,
        len(outcome.documents),
        read_count,
        usage.input_tokens,
        usage.output_tokens,
        usage.cost_usd,
    )


def _replace_bid_analysis(db: Session, job_id: int, notice_id: int, report: dict[str, Any]) -> None:
    """공고 결과를 이번 작업의 결과로 바꾼다. 같은 공고는 진행 중 작업이 하나뿐이라 동시에 바뀌지 않는다."""
    bid_analysis = crud.select_bid_analysis_by_notice_id(db, notice_id)
    if bid_analysis is None:
        bid_analysis = BidAnalysis(bid_notice_id=notice_id, created_at=func.now())
        crud.insert_bid_analysis(db, bid_analysis)
    bid_analysis.analysis_job_id = job_id
    bid_analysis.report = report
    bid_analysis.analyzed_at = func.now()
    bid_analysis.updated_at = func.now()


def _to_document_analysis(job_id: int, document: _Document) -> DocumentAnalysis:
    return DocumentAnalysis(
        analysis_job_id=job_id,
        bid_attachment_id=document.target.attachment_id,
        status=DocumentStatus.FAILED if document.text is None else DocumentStatus.SUCCESS,
        is_truncated=document.is_truncated,
        error_message=document.failure,
        created_at=func.now(),
    )


def _usage(context: AnalysisContext, answer: ClaudeAnswer | None) -> crud.ClaudeUsage:
    if answer is None:
        return crud.ClaudeUsage()
    input_cost = Decimal(answer.input_tokens) * context.input_usd_per_mtok
    output_cost = Decimal(answer.output_tokens) * context.output_usd_per_mtok
    return crud.ClaudeUsage(
        input_tokens=answer.input_tokens,
        output_tokens=answer.output_tokens,
        cost_usd=((input_cost + output_cost) / _MTOK).quantize(_COST_PLACES),
        model=answer.model,
        prompt_version=PROMPT_VERSION,
    )


def _mark_failed(context: AnalysisContext, job_id: int, answer: ClaudeAnswer | None) -> None:
    """예상하지 못한 오류로 끝난 작업을 실패로 남긴다. 그때까지 쓴 사용량도 기록한다."""
    try:
        with Session(context.engine) as db:
            crud.update_job_to_finished(
                db, job_id, JobStatus.FAILED, AnalysisFailure.UNEXPECTED, _usage(context, answer)
            )
            db.commit()
    except Exception:
        # DB까지 쓸 수 없으면 작업은 분석 중으로 남고, Spring Boot가 멈춘 작업으로 정리한다.
        logger.exception("분석 작업 %d를 실패로 기록하지 못했습니다", job_id)
