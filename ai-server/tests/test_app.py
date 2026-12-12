"""API 문서 경로 스위치 테스트.

백엔드가 Swagger를 `local` 프로필에서만 여는 것처럼, `API_DOCS_ENABLED`가 켜졌을 때만
`/docs`·`/redoc`·`/openapi.json`이 토큰 없이 열린다. 기본은 꺼짐이라 경로 자체가 없다.
"""

import pytest
from fastapi.testclient import TestClient

from src.app import create_app
from src.config import Settings

DOCS_PATHS = ["/docs", "/redoc", "/openapi.json"]


@pytest.mark.parametrize("path", DOCS_PATHS)
def test_docs_are_off_by_default(anon_client: TestClient, client: TestClient, path: str) -> None:
    # 토큰이 없으면 다른 경로처럼 401, 토큰이 있어도 경로가 없어 404
    assert anon_client.get(path).status_code == 401
    assert client.get(path).status_code == 404


@pytest.mark.parametrize("path", DOCS_PATHS)
def test_docs_open_without_token_when_enabled(settings: Settings, path: str) -> None:
    enabled = settings.model_copy(update={"api_docs_enabled": True})
    anon_client = TestClient(create_app(enabled))

    assert anon_client.get(path).status_code == 200


def test_openapi_schema_when_enabled(settings: Settings) -> None:
    enabled = settings.model_copy(update={"api_docs_enabled": True})

    response = TestClient(create_app(enabled)).get("/openapi.json")

    assert response.json()["info"]["title"] == "P-bit AI Server"


def test_other_paths_still_need_token_when_enabled(settings: Settings) -> None:
    enabled = settings.model_copy(update={"api_docs_enabled": True})

    assert TestClient(create_app(enabled)).get("/v1/unknown").status_code == 401
