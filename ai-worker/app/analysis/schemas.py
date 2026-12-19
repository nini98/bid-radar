from typing import Annotated

from pydantic import BaseModel, Field

from app.schemas import BaseSchema


class AnalyzeRequest(BaseSchema):
    job_id: Annotated[int, Field(gt=0, lt=2**63)]  # analysis_jobs.id는 BIGINT


class DocumentResult(BaseModel):
    """Claude가 문서 하나를 분석해 돌려주는 JSON. 프롬프트의 항목 이름과 같게 snake_case를 쓴다."""

    summary: str
    qualification_requirements: list[str]
    required_documents: list[str]
    risks: list[str]
    checklist: list[str]
