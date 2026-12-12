"""내부 토큰 인증 미들웨어 (순수 ASGI, interfaces.md > 3.2 · 5.1).

- 기본은 전부 막는다. `PUBLIC_PATHS`(`/health`·`/ready`)만 토큰 없이 허용한다.
- `API_DOCS_ENABLED`를 켰을 때만 `DOCS_PATHS`도 토큰 없이 허용한다 (브라우저는 토큰을 붙일 수 없다).
- 본문을 해석하기 전에 검사한다. 토큰이 없으면 깨진 JSON도 400이 아니라 401이다.
- 미들웨어에서 던진 예외는 FastAPI 예외 처리기를 거치지 않으므로, 401 봉투를 여기서 직접 만든다.
- 받은 토큰과 서버 토큰은 응답·로그에 남기지 않는다.
"""

import hmac

from starlette.types import ASGIApp, Receive, Scope, Send

from src.errors import error_response
from src.middleware import read_header
from src.schemas.error import ErrorCode

INTERNAL_TOKEN_HEADER = b"x-internal-token"

# Nginx·Docker 헬스체크가 토큰 없이 부른다 (3.2). /ready는 LLM 판정 구현에서 추가한다
PUBLIC_PATHS = frozenset({"/health", "/ready"})

# FastAPI 기본 문서 경로. oauth2-redirect는 Swagger UI가 함께 만드는 경로다
DOCS_PATHS = frozenset({"/docs", "/docs/oauth2-redirect", "/redoc", "/openapi.json"})


class InternalTokenMiddleware:
    def __init__(self, app: ASGIApp) -> None:
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        settings = scope["app"].state.settings
        path = scope["path"]
        if path in PUBLIC_PATHS or (settings.api_docs_enabled and path in DOCS_PATHS):
            await self.app(scope, receive, send)
            return

        received = read_header(scope, INTERNAL_TOKEN_HEADER)
        expected = settings.ai_internal_token.get_secret_value()

        if not received:
            message = "X-Internal-Token 헤더가 없습니다."
        elif not hmac.compare_digest(received.encode(), expected.encode()):
            # 맞는 앞부분 길이에 따라 비교 시간이 달라지지 않게 고정 시간으로 비교한다
            message = "X-Internal-Token이 일치하지 않습니다."
        else:
            await self.app(scope, receive, send)
            return

        response = error_response(settings.rubric_version, ErrorCode.UNAUTHORIZED, message)
        await response(scope, receive, send)
