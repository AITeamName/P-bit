"""내부 토큰 인증 테스트 (interfaces.md > 3.2 · 5.1).

`/health`·`/ready`만 토큰 없이 열리고, 나머지 모든 경로는 `X-Internal-Token`이 맞아야 한다.
토큰 검사는 본문 해석보다 먼저라, 토큰이 없으면 깨진 JSON도 400이 아니라 401이다.
"""

from typing import Any

import pytest
from fastapi.testclient import TestClient

from src.config import Settings

PROTECTED = "/v1/_test/request-id"
WRONG_TOKEN = "wrong-token-marker"


def assert_unauthorized(response: Any) -> dict[str, Any]:
    assert response.status_code == 401
    body: dict[str, Any] = response.json()
    assert set(body) == {"error"}
    assert body["error"]["code"] == "UNAUTHORIZED"
    assert body["error"]["retryable"] is False
    error: dict[str, Any] = body["error"]
    return error


def test_missing_token(anon_client: TestClient) -> None:
    error = assert_unauthorized(anon_client.get(PROTECTED))

    assert error["message"] == "X-Internal-Token 헤더가 없습니다."


def test_wrong_token(anon_client: TestClient, settings: Settings) -> None:
    response = anon_client.get(PROTECTED, headers={"X-Internal-Token": WRONG_TOKEN})

    error = assert_unauthorized(response)
    assert error["message"] == "X-Internal-Token이 일치하지 않습니다."
    # 받은 토큰도, 서버 토큰도 응답에 남기지 않는다
    assert WRONG_TOKEN not in response.text
    assert settings.ai_internal_token.get_secret_value() not in response.text


def test_correct_token_passes(client: TestClient) -> None:
    assert client.get(PROTECTED).status_code == 200


def test_token_check_runs_before_body_parsing(anon_client: TestClient) -> None:
    response = anon_client.post(
        "/v1/_test/echo", content='{"text": ', headers={"Content-Type": "application/json"}
    )

    assert_unauthorized(response)


def test_unauthorized_has_request_id(anon_client: TestClient) -> None:
    response = anon_client.get(PROTECTED, headers={"X-Request-Id": "req-401"})

    assert assert_unauthorized(response)["request_id"] == "req-401"


def test_no_www_authenticate_header(anon_client: TestClient) -> None:
    # 계약에 없는 헤더는 붙이지 않는다
    assert "www-authenticate" not in anon_client.get(PROTECTED).headers


def test_health_is_public(anon_client: TestClient) -> None:
    assert anon_client.get("/health").status_code == 200


def test_ready_is_public(anon_client: TestClient) -> None:
    # /ready는 아직 없지만(LLM 판정 구현에서 추가) 허용 목록에 있어 401이 아니라 404다
    assert anon_client.get("/ready").status_code == 404


@pytest.mark.parametrize("path", ["/unknown", "/v1/unknown", "/healthz"])
def test_unknown_path_needs_token_first(
    anon_client: TestClient, client: TestClient, path: str
) -> None:
    # 기본은 전부 막는다. 토큰이 맞을 때만 404가 보인다
    assert_unauthorized(anon_client.get(path))
    assert client.get(path).status_code == 404
