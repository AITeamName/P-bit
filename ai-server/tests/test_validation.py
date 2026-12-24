"""입력 검증 실패 → 400 VALIDATION_ERROR 봉투 테스트 (interfaces.md > 3.8 · 3.10).

FastAPI 기본 422(`detail` + 입력값 에코)가 나가지 않아야 한다.
응답 어디에도 요청 본문 값이 없어야 한다.
"""

from typing import Any

import pytest
from fastapi.testclient import TestClient

ECHO = "/v1/_test/echo"
# 응답에 섞여 나오면 안 되는 표식 문자열
MARKER = "secret-prompt-marker"


def assert_validation_error(response: Any) -> dict[str, Any]:
    assert response.status_code == 400
    body: dict[str, Any] = response.json()
    assert set(body) == {"error"}
    assert body["error"]["code"] == "VALIDATION_ERROR"
    assert body["error"]["retryable"] is False
    assert MARKER not in response.text
    error: dict[str, Any] = body["error"]
    return error


def test_missing_field(client: TestClient) -> None:
    error = assert_validation_error(client.post(ECHO, json={"text": "hi"}))

    assert error["message"] == "요청이 계약과 다릅니다: body.language(missing)"


def test_unknown_enum_value(client: TestClient) -> None:
    error = assert_validation_error(client.post(ECHO, json={"text": "hi", "language": "en"}))

    assert error["message"] == "요청이 계약과 다릅니다: body.language(enum)"


def test_length_violation_does_not_echo_input(client: TestClient) -> None:
    error = assert_validation_error(client.post(ECHO, json={"text": MARKER, "language": "ko"}))

    assert error["message"] == "요청이 계약과 다릅니다: body.text(string_too_long)"


def test_wrong_type_does_not_echo_input(client: TestClient) -> None:
    assert_validation_error(client.post(ECHO, json={"text": ["hi", MARKER], "language": "ko"}))


def test_broken_json(client: TestClient) -> None:
    response = client.post(
        ECHO, content=f'{{"text": "{MARKER}', headers={"Content-Type": "application/json"}
    )

    error = assert_validation_error(response)
    assert "json_invalid" in error["message"]


def test_empty_body(client: TestClient) -> None:
    error = assert_validation_error(client.post(ECHO))

    assert error["message"] == "요청이 계약과 다릅니다: body(missing)"


@pytest.mark.parametrize("params", [{}, {"count": MARKER}])
def test_query_validation(client: TestClient, params: dict[str, str]) -> None:
    assert_validation_error(client.get("/v1/_test/query", params=params))


def test_unknown_field_is_ignored(client: TestClient) -> None:
    # 계약에 없는 필드는 거부하지 않는다 (필드 추가는 하위 호환, 3.8)
    response = client.post(ECHO, json={"text": "hi", "language": "ko", "new_field": 1})

    assert response.status_code == 200
    assert response.json() == {"text": "hi", "language": "ko"}


def test_validation_error_has_request_id(client: TestClient) -> None:
    response = client.post(ECHO, json={}, headers={"X-Request-Id": "req-400"})

    assert assert_validation_error(response)["request_id"] == "req-400"
