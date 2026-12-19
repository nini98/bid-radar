from fastapi import Request

from app.analysis.service import AnalysisContext
from app.config import get_settings


def get_analysis_context(request: Request) -> AnalysisContext:
    """lifespan이 만든 엔진과 Claude 클라이언트에 설정값을 묶는다.

    테스트는 이 의존성을 바꿔 가짜 Claude를 넣는다.
    """
    settings = get_settings()
    return AnalysisContext(
        engine=request.app.state.engine,
        client=request.app.state.anthropic,
        model=settings.anthropic_model,
        input_usd_per_mtok=settings.anthropic_input_usd_per_mtok,
        output_usd_per_mtok=settings.anthropic_output_usd_per_mtok,
        storage_root=settings.attachment_storage_root,
        max_document_chars=settings.max_document_chars,
    )
