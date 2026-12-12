"""요청 ID 전파 테스트 (interfaces.md > 5.1).

`X-Request-Id`를 받으면 그 값을, 없으면 서버가 만든 UUID를 요청 처리 중에 꺼내 쓸 수 있어야 한다.
"""

import uuid

import pytest
from fastapi.testclient import TestClient

ECHO_PATH = "/v1/_test/request-id"


def test_uses_received_header(client: TestClient) -> None:
    response = client.get(ECHO_PATH, headers={"X-Request-Id": "abc"})

    assert response.json() == {"request_id": "abc"}


@pytest.mark.parametrize("headers", [{}, {"X-Request-Id": ""}, {"X-Request-Id": "   "}])
def test_generates_uuid_when_missing_or_blank(client: TestClient, headers: dict[str, str]) -> None:
    request_id = client.get(ECHO_PATH, headers=headers).json()["request_id"]

    assert uuid.UUID(request_id).version == 4


def test_generated_ids_differ_per_request(client: TestClient) -> None:
    first = client.get(ECHO_PATH).json()["request_id"]
    second = client.get(ECHO_PATH).json()["request_id"]

    assert first != second


def test_does_not_echo_header_in_response(client: TestClient) -> None:
    # 계약은 본문(meta·error)에만 기록한다. 응답 헤더로 되돌려 보내지 않는다
    response = client.get(ECHO_PATH, headers={"X-Request-Id": "abc"})

    assert "x-request-id" not in response.headers
