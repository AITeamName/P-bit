"""공용 fixture.

테스트는 `src.main`을 import하지 않고 `create_app`으로 앱을 직접 만든다.
설정은 셸 환경변수·`.env` 대신 아래 테스트 값으로 넣는다.
공통 계층을 확인하는 테스트 전용 라우트는 여기서만 붙인다 (운영 코드에는 없음).
"""

import pytest
from fastapi import APIRouter, FastAPI, Request
from fastapi.testclient import TestClient
from pydantic import BaseModel, Field

from src.app import create_app
from src.config import Settings, load_settings
from src.errors import ApiError
from src.middleware import current_request_id
from src.schemas.common import Language, Meta, build_meta
from src.schemas.error import ErrorCode

# 실제와 다른 값을 써서, 응답의 값이 코드가 아니라 설정에서 왔음을 확인한다
TEST_INTERNAL_TOKEN = "test-internal-token"
TEST_RUBRIC_VERSION = "v0.0-test"

test_router = APIRouter(prefix="/v1/_test")


@test_router.get("/request-id")
async def echo_request_id() -> dict[str, str]:
    return {"request_id": current_request_id()}


@test_router.get("/raise/{code}")
async def raise_error(
    code: ErrorCode, message: str | None = None, retry_after: int | None = None
) -> None:
    raise ApiError(code, message=message, retry_after=retry_after)


@test_router.get("/meta")
async def echo_meta(request: Request) -> Meta:
    return build_meta(request)


class EchoRequest(BaseModel):
    # 필수 필드 · 길이 제한 · 열거형을 하나씩 가진 검증용 요청 모델
    text: str = Field(min_length=1, max_length=10)
    language: Language


@test_router.post("/echo")
async def echo(body: EchoRequest) -> EchoRequest:
    return body


@test_router.get("/query")
async def echo_query(count: int) -> dict[str, int]:
    return {"count": count}


@pytest.fixture
def settings() -> Settings:
    return load_settings(
        _env_file=None,
        ai_internal_token=TEST_INTERNAL_TOKEN,
        rubric_version=TEST_RUBRIC_VERSION,
        log_level="INFO",
    )


@pytest.fixture
def app(settings: Settings) -> FastAPI:
    app = create_app(settings)
    app.include_router(test_router)
    return app


@pytest.fixture
def client(app: FastAPI) -> TestClient:
    # Spring처럼 모든 요청에 내부 토큰을 붙인다
    return TestClient(app, headers={"X-Internal-Token": TEST_INTERNAL_TOKEN})


@pytest.fixture
def anon_client(app: FastAPI) -> TestClient:
    # 토큰 없이 부르는 쪽 (헬스체크, 잘못된 호출자)
    return TestClient(app)
