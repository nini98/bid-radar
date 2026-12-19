from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import anthropic
from fastapi import FastAPI

from app.analysis.constants import CLAUDE_TIMEOUT_SECONDS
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
    app.state.anthropic = anthropic.Anthropic(
        api_key=settings.anthropic_api_key.get_secret_value(), timeout=CLAUDE_TIMEOUT_SECONDS
    )
    yield
    app.state.anthropic.close()
    app.state.engine.dispose()


app = FastAPI(title="Bid Radar AI Worker", lifespan=lifespan)
app.middleware("http")(request_id)
register_exception_handlers(app)
app.include_router(api_router)
