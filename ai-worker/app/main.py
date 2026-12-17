from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.config import get_settings
from app.database import create_db_engine
from app.exceptions import register_exception_handlers
from app.logging_config import setup_logging
from app.middleware import request_id
from app.router import api_router

settings = get_settings()
setup_logging(settings.log_level)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    app.state.engine = create_db_engine(settings)
    yield
    app.state.engine.dispose()


app = FastAPI(title="Bid Radar AI Worker", lifespan=lifespan)
app.middleware("http")(request_id)
register_exception_handlers(app)
app.include_router(api_router)
