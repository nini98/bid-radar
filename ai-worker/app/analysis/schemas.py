from typing import Annotated

from pydantic import BaseModel, Field, StringConstraints

from app.schemas import BaseSchema


class AnalyzeRequest(BaseSchema):
    job_id: Annotated[int, Field(gt=0, lt=2**63)]  # analysis_jobs.id는 BIGINT


# 아래는 Claude가 돌려주는 JSON이다. 프롬프트의 항목 이름과 같게 snake_case를 쓴다.
# 출처(sources)는 프롬프트에서 준 문서 번호다. 첨부파일 id로 바꾸는 일은 report.py가 맡는다.

Text = Annotated[str, StringConstraints(strip_whitespace=True)]
RequiredText = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]
Sources = Annotated[list[int], Field(min_length=1)]


class Overview(BaseModel):
    title: RequiredText
    work: RequiredText
    amount: Text | None
    period: Text | None
    award_method: Text | None
    participation: Text | None


class ReportItem(BaseModel):
    title: RequiredText
    detail: Text  # 덧붙일 내용이 없으면 빈 문자열
    sources: Sources


class Evaluation(BaseModel):
    technical_weight: int | None
    price_weight: int | None
    items: list[ReportItem]


class ScheduleItem(BaseModel):
    when: RequiredText
    title: RequiredText
    detail: Text
    sources: Sources


class DocumentGroup(BaseModel):
    stage: RequiredText
    documents: Annotated[list[RequiredText], Field(min_length=1)]
    sources: Sources


class AnalysisReport(BaseModel):
    """공고 하나를 입찰 검토 순서로 정리한 결과."""

    overview: Overview
    disqualifiers: list[ReportItem]
    evaluation: Evaluation
    schedule: list[ScheduleItem]
    document_groups: list[DocumentGroup]
    documents_note: Text | None
    burdens: list[ReportItem]
    questions: list[ReportItem]
    construction_details: list[ReportItem]
