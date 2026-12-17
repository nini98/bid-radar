from sqlalchemy import select
from sqlalchemy.orm import Session


def select_one(db: Session) -> None:
    db.scalar(select(1))
