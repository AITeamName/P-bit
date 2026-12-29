"""FastAPI 앱 생성.

`create_app`이 설정을 받아 라우터·예외 처리기·미들웨어를 붙여 FastAPI 앱을 만든다.
테스트는 이 함수로 앱을 직접 만들고, 실행용 앱 객체는 `src/main.py`에 둔다.

루브릭(`prompts/rubric/{RUBRIC_VERSION}/`)도 여기서 한 번 읽는다
(`docs/dev/llm/model-design.md` > 4.1).
읽지 못해도 앱은 뜬다. `/health`는 200이고, 루브릭이 필요한 엔드포인트만 `get_rubric`
의존성으로 `503 RUBRIC_NOT_LOADED`를 낸다 (`docs/dev/specs/interfaces.md` > 3.10).
"""

import logging
from pathlib import Path

from fastapi import FastAPI

from src.auth import InternalTokenMiddleware
from src.config import Settings, get_settings
from src.errors import register_error_handlers
from src.middleware import RequestIdMiddleware
from src.routers import ambiguity, health, rubric
from src.services.rubric import RUBRIC_ROOT, Rubric, RubricLoadError, load_rubric

logger = logging.getLogger(__name__)


def create_app(settings: Settings | None = None, rubric_root: Path = RUBRIC_ROOT) -> FastAPI:
    # 설정을 넘기지 않으면 실행 환경에서 읽는다. 키가 없으면 여기서 시작에 실패한다
    settings = settings or get_settings()
    logging.getLogger().setLevel(settings.log_level)

    # API 문서 경로는 스위치를 켰을 때만 만든다. 꺼져 있으면 경로 자체가 없다
    docs = settings.api_docs_enabled
    app = FastAPI(
        title="P-bit AI Server",
        version="0.1.0",
        docs_url="/docs" if docs else None,
        redoc_url="/redoc" if docs else None,
        openapi_url="/openapi.json" if docs else None,
    )
    # 미들웨어·예외 처리기는 요청의 앱에서 이 설정을 꺼내 쓴다
    app.state.settings = settings
    app.state.rubric = _load_rubric_or_none(settings.rubric_version, rubric_root)
    app.include_router(health.router)
    app.include_router(ambiguity.router)
    app.include_router(rubric.router)
    register_error_handlers(app)

    # 나중에 추가한 미들웨어가 바깥에서 먼저 실행된다.
    # 실행 순서: 요청 ID → 내부 토큰 인증 → 라우터 (401에도 요청 ID가 들어간다)
    app.add_middleware(InternalTokenMiddleware)
    app.add_middleware(RequestIdMiddleware)
    return app


def _load_rubric_or_none(version: str, root: Path) -> Rubric | None:
    try:
        return load_rubric(version, root)
    except RubricLoadError as error:
        # 메시지에는 버전·파일·이유만 있다 (요청 값 없음)
        logger.error("루브릭을 로드하지 못했다: %s", error)
        return None
