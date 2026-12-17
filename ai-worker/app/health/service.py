from sqlalchemy.exc import OperationalError
from sqlalchemy.orm import Session

from app.exceptions import ApiException
from app.health import crud
from app.schemas import ResultCode


def check_database(db: Session) -> None:
    try:
        crud.select_one(db)
    except OperationalError as e:
        raise ApiException(ResultCode.DATABASE_UNAVAILABLE) from e
