from typing import Annotated

from fastapi import APIRouter, BackgroundTasks, Depends
from sqlalchemy.orm import Session

from app.analysis import service
from app.analysis.dependencies import get_analysis_context
from app.analysis.schemas import AnalyzeRequest
from app.analysis.service import AnalysisContext
from app.database import get_db
from app.schemas import ApiResponse

router = APIRouter(tags=["analysis"])


@router.post("/analyze")
def analyze(
    body: AnalyzeRequest,
    background_tasks: BackgroundTasks,
    db: Annotated[Session, Depends(get_db)],
    context: Annotated[AnalysisContext, Depends(get_analysis_context)],
) -> ApiResponse[None]:
    """작업을 분석 중으로 바꾸고 바로 응답한다. 분석은 응답을 보낸 뒤 이어서 실행한다."""
    service.start_analysis(db, body.job_id)
    background_tasks.add_task(service.run_analysis, context, body.job_id)
    return ApiResponse.success()
