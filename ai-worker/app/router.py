from fastapi import APIRouter

from app.analysis.router import router as analysis_router
from app.health.router import router as health_router

# 사용자 인증은 Spring Boot가 맡으므로 로그인 필요 묶음을 두지 않는다 (ai-worker-rule.md §1).
api_router = APIRouter()
api_router.include_router(health_router)
api_router.include_router(analysis_router)
