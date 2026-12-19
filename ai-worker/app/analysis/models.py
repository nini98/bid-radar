from datetime import datetime
from decimal import Decimal
from typing import Any

from sqlalchemy import BigInteger, Boolean, DateTime, ForeignKey, Integer, Numeric, SmallInteger, String, Text
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import Mapped, mapped_column

from app.database import Base

# 테이블은 Flyway(V4, V17, V18, V20)가 만든다. 여기서는 AI Worker가 쓰는 컬럼만 매핑한다.


class BidAttachment(Base):
    """Spring Boot가 쓰는 첨부파일 정보. AI Worker는 읽기만 한다."""

    __tablename__ = "bid_attachments"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    bid_notice_id: Mapped[int] = mapped_column(BigInteger)
    file_name: Mapped[str] = mapped_column(String(500))
    storage_path: Mapped[str | None] = mapped_column(Text)  # 저장 폴더 기준 상대 경로. 받지 못했으면 NULL
    is_downloaded: Mapped[bool] = mapped_column(Boolean)


class AnalysisJob(Base):
    """Spring Boot가 PENDING으로 만들고, 이후 상태와 사용량은 AI Worker가 바꾼다."""

    __tablename__ = "analysis_jobs"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    bid_notice_id: Mapped[int] = mapped_column(BigInteger)
    status: Mapped[str] = mapped_column(String(20))
    error_message: Mapped[str | None] = mapped_column(Text)
    input_tokens: Mapped[int | None] = mapped_column(Integer)
    output_tokens: Mapped[int | None] = mapped_column(Integer)
    cost_usd: Mapped[Decimal | None] = mapped_column(Numeric(10, 6))
    started_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    finished_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class AnalysisJobAttachment(Base):
    """분석 작업의 대상 파일과 우선순위. Spring Boot가 쓰고 AI Worker는 읽기만 한다."""

    __tablename__ = "analysis_job_attachments"

    analysis_job_id: Mapped[int] = mapped_column(ForeignKey("analysis_jobs.id"), primary_key=True)
    bid_attachment_id: Mapped[int] = mapped_column(ForeignKey("bid_attachments.id"), primary_key=True)
    priority: Mapped[int] = mapped_column(SmallInteger)


class DocumentAnalysis(Base):
    """파일별 분석 결과. 작업마다 새 행을 쌓는다."""

    __tablename__ = "document_analyses"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    analysis_job_id: Mapped[int] = mapped_column(ForeignKey("analysis_jobs.id"))
    bid_attachment_id: Mapped[int] = mapped_column(ForeignKey("bid_attachments.id"))
    status: Mapped[str] = mapped_column(String(20))
    summary: Mapped[str | None] = mapped_column(Text)
    qualification_requirements: Mapped[list[str] | None] = mapped_column(JSONB)
    required_documents: Mapped[list[str] | None] = mapped_column(JSONB)
    risks: Mapped[list[str] | None] = mapped_column(JSONB)
    checklist: Mapped[list[str] | None] = mapped_column(JSONB)
    is_truncated: Mapped[bool] = mapped_column(Boolean)
    model: Mapped[str | None] = mapped_column(String(100))
    prompt_version: Mapped[str | None] = mapped_column(String(20))
    raw_response: Mapped[str | None] = mapped_column(Text)
    error_message: Mapped[str | None] = mapped_column(Text)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))


class BidAnalysis(Base):
    """공고 단위로 합친 최신 성공 결과. 공고당 한 행이다."""

    __tablename__ = "bid_analyses"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    bid_notice_id: Mapped[int] = mapped_column(BigInteger)
    analysis_job_id: Mapped[int] = mapped_column(ForeignKey("analysis_jobs.id"))
    summary: Mapped[str] = mapped_column(Text)
    # 항목마다 {"text": 문장, "sourceAttachmentIds": [첨부파일 id, ...]}
    qualification_requirements: Mapped[list[dict[str, Any]]] = mapped_column(JSONB)
    required_documents: Mapped[list[dict[str, Any]]] = mapped_column(JSONB)
    risks: Mapped[list[dict[str, Any]]] = mapped_column(JSONB)
    checklist: Mapped[list[dict[str, Any]]] = mapped_column(JSONB)
    analyzed_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
