"""요청 공통 미들웨어 (순수 ASGI).

- `RequestIdMiddleware`: `X-Request-Id`를 읽어 요청 컨텍스트에 둔다. 없거나 비면 UUID4를 만든다
  (`docs/dev/specs/interfaces.md` > 5.1). 본문을 해석하기 전에 읽어, 깨진 요청에도 ID가 남는다.

요청 ID는 응답 헤더로 되돌려 보내지 않는다. 응답 본문(`meta`·`error`)에만 기록한다.
"""

import uuid
from contextvars import ContextVar

from starlette.types import ASGIApp, Receive, Scope, Send

REQUEST_ID_HEADER = b"x-request-id"

_request_id: ContextVar[str | None] = ContextVar("request_id", default=None)


def current_request_id() -> str:
    """처리 중인 요청의 ID. 미들웨어를 거치지 않은 곳에서 부르면 새 UUID를 만든다."""
    return _request_id.get() or _new_request_id()


def _new_request_id() -> str:
    return str(uuid.uuid4())


def _read_header(scope: Scope, name: bytes) -> str:
    # ASGI 헤더 이름은 소문자 바이트, 값은 latin-1 바이트다
    for key, value in scope["headers"]:
        if key == name:
            return str(value.decode("latin-1")).strip()
    return ""


class RequestIdMiddleware:
    def __init__(self, app: ASGIApp) -> None:
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        request_id = _read_header(scope, REQUEST_ID_HEADER) or _new_request_id()
        token = _request_id.set(request_id)
        try:
            await self.app(scope, receive, send)
        finally:
            # 다음 요청에 값이 남지 않게 되돌린다
            _request_id.reset(token)
