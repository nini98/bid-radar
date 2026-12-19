import logging
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
from decimal import Decimal
from pathlib import Path

import anthropic
from sqlalchemy import Engine, func
from sqlalchemy.orm import Session

from app.analysis import crud
from app.analysis.claude import ClaudeAnswer, ask_claude
from app.analysis.constants import PROMPT_VERSION, AnalysisFailure, DocumentStatus, JobStatus
from app.analysis.merge import SucceededDocument, merge_results
from app.analysis.models import BidAnalysis, DocumentAnalysis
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
    priority: int
    storage_path: str | None  # 받지 못한 파일은 None


@dataclass(frozen=True)
class _DocumentOutcome:
    target: _Target
    is_truncated: bool = False
    answer: ClaudeAnswer | None = None  # Claude를 호출했으면 실패해도 남는다 (사용량 기록)
    failure: str | None = None

    @property
    def succeeded(self) -> bool:
        return self.failure is None and self.answer is not None and self.answer.result is not None


def start_analysis(db: Session, job_id: int) -> None:
    """대기 중인 작업을 분석 중으로 바꾼다. 이 호출이 성공한 요청만 분석을 실행한다."""
    if crud.update_job_to_analyzing(db, job_id) == 0:
        if not crud.exists_job_by_id(db, job_id):
            raise ApiException(ResultCode.ANALYSIS_JOB_NOT_FOUND)
        raise ApiException(ResultCode.ANALYSIS_JOB_NOT_PENDING)
    db.commit()


def run_analysis(context: AnalysisContext, job_id: int) -> None:
    """분석 중인 작업을 끝까지 처리한다. 백그라운드에서 실행되므로 예외를 밖으로 던지지 않는다."""
    outcomes: list[_DocumentOutcome] = []
    try:
        notice_id, targets = _load_targets(context.engine, job_id)
        outcomes = _analyze_documents(context, targets)
        _save_result(context, job_id, notice_id, outcomes)
    except Exception:
        logger.exception("분석 작업 %d 처리 중 오류", job_id)
        _mark_failed(context, job_id, outcomes)


def _load_targets(engine: Engine, job_id: int) -> tuple[int, list[_Target]]:
    with Session(engine) as db:
        job = crud.select_job_by_id(db, job_id)
        if job is None:
            raise LookupError(f"분석 작업이 없습니다: {job_id}")
        targets = [
            _Target(
                attachment_id=attachment.id,
                priority=target.priority,
                storage_path=attachment.storage_path if attachment.is_downloaded else None,
            )
            for target, attachment in crud.select_targets_by_job_id(db, job_id)
        ]
        return job.bid_notice_id, targets


def _analyze_documents(context: AnalysisContext, targets: list[_Target]) -> list[_DocumentOutcome]:
    if not targets:
        return []
    # 문서마다 Claude 응답을 기다리는 시간이 대부분이라 동시에 보낸다. 전체 시간은 가장 긴 문서만큼 걸린다.
    with ThreadPoolExecutor(max_workers=len(targets)) as executor:
        return list(executor.map(lambda target: _analyze_document_isolated(context, target), targets))


def _analyze_document_isolated(context: AnalysisContext, target: _Target) -> _DocumentOutcome:
    """예상하지 못한 오류도 이 문서의 실패로 남겨, 다른 문서의 결과와 사용량을 지킨다."""
    try:
        return _analyze_document(context, target)
    except Exception:
        logger.exception("첨부파일 %d 분석 중 예상하지 못한 오류", target.attachment_id)
        return _DocumentOutcome(target, failure=AnalysisFailure.UNEXPECTED)


def _analyze_document(context: AnalysisContext, target: _Target) -> _DocumentOutcome:
    """문서 하나를 분석한다. 이 문서의 실패는 결과에 담고, 다른 문서 분석을 막지 않는다."""
    if target.storage_path is None:
        return _DocumentOutcome(target, failure=AnalysisFailure.NOT_DOWNLOADED)
    try:
        path = _resolve_attachment_path(context.storage_root, target.storage_path)
        if path is None:
            return _DocumentOutcome(target, failure=AnalysisFailure.FILE_UNREADABLE)
        extracted = extract_text(path, context.max_document_chars)
    except ExtractionError as e:
        return _DocumentOutcome(target, failure=e.failure.value)
    except (OSError, RuntimeError) as e:  # 3.12의 resolve()는 순환 링크에 RuntimeError를 낸다
        logger.warning("첨부파일 %d을 읽지 못했습니다: %s", target.attachment_id, e)
        return _DocumentOutcome(target, failure=AnalysisFailure.FILE_UNREADABLE)

    try:
        answer = ask_claude(context.client, context.model, extracted.text)
    except anthropic.APIError as e:
        logger.warning("첨부파일 %d 분석 중 Claude API 오류: %s", target.attachment_id, e)
        return _DocumentOutcome(
            target, is_truncated=extracted.is_truncated, failure=AnalysisFailure.CLAUDE_UNAVAILABLE
        )
    return _DocumentOutcome(
        target, is_truncated=extracted.is_truncated, answer=answer, failure=answer.failure
    )


def _resolve_attachment_path(storage_root: Path, storage_path: str) -> Path | None:
    """저장 폴더 밖을 가리키는 경로는 읽지 않는다."""
    root = storage_root.resolve()
    path = (root / storage_path).resolve()
    return path if path.is_relative_to(root) else None


def _save_result(
    context: AnalysisContext, job_id: int, notice_id: int, outcomes: list[_DocumentOutcome]
) -> None:
    """문서별 결과, 공고 결과, 작업 상태를 한 트랜잭션으로 저장한다."""
    succeeded = [o for o in outcomes if o.succeeded]
    if not outcomes:
        status, error_message = JobStatus.FAILED, AnalysisFailure.NO_TARGET
    elif not succeeded:
        status, error_message = JobStatus.FAILED, AnalysisFailure.ALL_DOCUMENTS_FAILED
    elif len(succeeded) < len(outcomes):
        status, error_message = JobStatus.PARTIAL, None
    else:
        status, error_message = JobStatus.COMPLETED, None
    input_tokens, output_tokens, cost = _usage(context, outcomes)

    with Session(context.engine) as db:
        finished = crud.update_job_to_finished(
            db, job_id, status, error_message, input_tokens, output_tokens, cost
        )
        if finished == 0:
            # 분석하는 동안 Spring Boot가 멈춘 작업으로 정리했다. 늦게 끝난 결과로 덮어쓰지 않는다.
            logger.warning("분석 작업 %d가 더 이상 분석 중이 아니라 결과를 저장하지 않습니다", job_id)
            return
        for outcome in outcomes:
            crud.insert_document_analysis(db, _to_document_analysis(job_id, outcome))
        if succeeded:
            _replace_bid_analysis(db, job_id, notice_id, succeeded)
        db.commit()

    logger.info(
        "분석 작업 %d 종료: %s (문서 %d개 중 %d개 성공, 토큰 %d/%d, $%s)",
        job_id,
        status,
        len(outcomes),
        len(succeeded),
        input_tokens,
        output_tokens,
        cost,
    )


def _replace_bid_analysis(
    db: Session, job_id: int, notice_id: int, succeeded: list[_DocumentOutcome]
) -> None:
    """공고 결과를 이번 작업의 결과로 바꾼다. 같은 공고는 진행 중 작업이 하나뿐이라 동시에 바뀌지 않는다."""
    merged = merge_results(
        [
            SucceededDocument(o.target.attachment_id, o.target.priority, o.answer.result)
            for o in succeeded
            if o.answer is not None and o.answer.result is not None
        ]
    )
    bid_analysis = crud.select_bid_analysis_by_notice_id(db, notice_id)
    if bid_analysis is None:
        bid_analysis = BidAnalysis(bid_notice_id=notice_id, created_at=func.now())
        crud.insert_bid_analysis(db, bid_analysis)
    bid_analysis.analysis_job_id = job_id
    bid_analysis.summary = merged.summary
    bid_analysis.qualification_requirements = merged.qualification_requirements
    bid_analysis.required_documents = merged.required_documents
    bid_analysis.risks = merged.risks
    bid_analysis.checklist = merged.checklist
    bid_analysis.analyzed_at = func.now()
    bid_analysis.updated_at = func.now()


def _to_document_analysis(job_id: int, outcome: _DocumentOutcome) -> DocumentAnalysis:
    answer = outcome.answer
    row = DocumentAnalysis(
        analysis_job_id=job_id,
        bid_attachment_id=outcome.target.attachment_id,
        is_truncated=outcome.is_truncated,
        model=answer.model if answer else None,
        prompt_version=PROMPT_VERSION if answer else None,
        created_at=func.now(),
    )
    if outcome.succeeded and answer is not None and answer.result is not None:
        row.status = DocumentStatus.SUCCESS
        row.summary = answer.result.summary
        row.qualification_requirements = answer.result.qualification_requirements
        row.required_documents = answer.result.required_documents
        row.risks = answer.result.risks
        row.checklist = answer.result.checklist
    else:
        row.status = DocumentStatus.FAILED
        row.error_message = outcome.failure
        # 실패 원인을 확인할 수 있게 Claude의 원래 응답을 남긴다.
        row.raw_response = answer.raw_text if answer else None
    return row


def _usage(context: AnalysisContext, outcomes: list[_DocumentOutcome]) -> tuple[int, int, Decimal]:
    """실패한 문서를 포함해 Claude를 호출한 모든 문서의 사용량을 합친다."""
    answers = [o.answer for o in outcomes if o.answer is not None]
    input_tokens = sum(a.input_tokens for a in answers)
    output_tokens = sum(a.output_tokens for a in answers)
    input_cost = Decimal(input_tokens) * context.input_usd_per_mtok
    output_cost = Decimal(output_tokens) * context.output_usd_per_mtok
    cost = (input_cost + output_cost) / _MTOK
    return input_tokens, output_tokens, cost.quantize(_COST_PLACES)


def _mark_failed(context: AnalysisContext, job_id: int, outcomes: list[_DocumentOutcome]) -> None:
    """예상하지 못한 오류로 끝난 작업을 실패로 남긴다. 그때까지 쓴 사용량도 기록한다."""
    try:
        input_tokens, output_tokens, cost = _usage(context, outcomes)
        with Session(context.engine) as db:
            crud.update_job_to_finished(
                db, job_id, JobStatus.FAILED, AnalysisFailure.UNEXPECTED, input_tokens, output_tokens, cost
            )
            db.commit()
    except Exception:
        # DB까지 쓸 수 없으면 작업은 분석 중으로 남고, Spring Boot가 멈춘 작업으로 정리한다.
        logger.exception("분석 작업 %d를 실패로 기록하지 못했습니다", job_id)
