from dataclasses import dataclass
from decimal import Decimal

from sqlalchemy import exists, func, select, update
from sqlalchemy.orm import Session

from app.analysis.constants import JobStatus
from app.analysis.models import (
    AnalysisJob,
    AnalysisJobAttachment,
    BidAnalysis,
    BidAttachment,
    DocumentAnalysis,
)


@dataclass(frozen=True)
class ClaudeUsage:
    """작업에 기록할 Claude 호출 정보. 호출하지 않았으면 기본값이다."""

    input_tokens: int = 0
    output_tokens: int = 0
    cost_usd: Decimal = Decimal(0)
    model: str | None = None
    prompt_version: str | None = None


def exists_job_by_id(db: Session, job_id: int) -> bool:
    return bool(db.scalar(select(exists().where(AnalysisJob.id == job_id))))


def select_job_by_id(db: Session, job_id: int) -> AnalysisJob | None:
    return db.scalar(select(AnalysisJob).where(AnalysisJob.id == job_id))


def update_job_to_analyzing(db: Session, job_id: int) -> int:
    """대기 중인 작업만 분석 중으로 바꾼다. 같은 작업을 두 번 처리하지 않도록 조건부 UPDATE로 한다."""
    result = db.execute(
        update(AnalysisJob)
        .where(AnalysisJob.id == job_id, AnalysisJob.status == JobStatus.PENDING)
        .values(status=JobStatus.ANALYZING, started_at=func.now(), updated_at=func.now())
    )
    return result.rowcount


def update_job_to_finished(
    db: Session,
    job_id: int,
    status: JobStatus,
    error_message: str | None,
    usage: ClaudeUsage,
    raw_response: str | None = None,
) -> int:
    """분석 중인 작업만 끝낸다. 그 사이 Spring Boot가 멈춘 작업으로 정리했다면 0을 반환한다."""
    result = db.execute(
        update(AnalysisJob)
        .where(AnalysisJob.id == job_id, AnalysisJob.status == JobStatus.ANALYZING)
        .values(
            status=status,
            error_message=error_message,
            input_tokens=usage.input_tokens,
            output_tokens=usage.output_tokens,
            cost_usd=usage.cost_usd,
            model=usage.model,
            prompt_version=usage.prompt_version,
            raw_response=raw_response,
            finished_at=func.now(),
            updated_at=func.now(),
        )
    )
    return result.rowcount


def select_targets_by_job_id(db: Session, job_id: int) -> list[tuple[AnalysisJobAttachment, BidAttachment]]:
    """분석 대상 파일을 우선순위 순서로 조회한다."""
    stmt = (
        select(AnalysisJobAttachment, BidAttachment)
        .join(BidAttachment, BidAttachment.id == AnalysisJobAttachment.bid_attachment_id)
        .where(AnalysisJobAttachment.analysis_job_id == job_id)
        .order_by(AnalysisJobAttachment.priority)
    )
    return [(target, attachment) for target, attachment in db.execute(stmt)]


def select_current_attachments_by_notice_id(db: Session, bid_notice_id: int) -> list[BidAttachment]:
    """변경공고로 바뀌기 전 차수를 뺀 공고의 첨부파일을 조회한다."""
    stmt = (
        select(BidAttachment)
        .where(BidAttachment.bid_notice_id == bid_notice_id, BidAttachment.superseded.is_(False))
        .order_by(BidAttachment.id)
    )
    return list(db.scalars(stmt))


def insert_document_analysis(db: Session, document_analysis: DocumentAnalysis) -> None:
    db.add(document_analysis)


def select_bid_analysis_by_notice_id(db: Session, bid_notice_id: int) -> BidAnalysis | None:
    return db.scalar(select(BidAnalysis).where(BidAnalysis.bid_notice_id == bid_notice_id))


def insert_bid_analysis(db: Session, bid_analysis: BidAnalysis) -> None:
    db.add(bid_analysis)
