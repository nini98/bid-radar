from typing import Annotated

from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session

from app.database import get_db
from app.health import service
from app.schemas import ApiResponse

router = APIRouter(prefix="/health", tags=["health"])


@router.get("")
def check_health(db: Annotated[Session, Depends(get_db)]) -> ApiResponse[None]:
    service.check_database(db)
    return ApiResponse.success()
