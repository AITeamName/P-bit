"""`GET /v1/rubric/version` 테스트 (interfaces.md > 3.13)."""

from fastapi import FastAPI
from fastapi.testclient import TestClient

URL = "/v1/rubric/version"


def test_returns_loaded_rubric(rubric_client: TestClient) -> None:
    response = rubric_client.get(URL)

    # 3.13 Response (200) 예시 그대로. meta는 없다
    assert response.status_code == 200
    assert response.json() == {
        "rubric_version": "v1.0",
        "elements": ["purpose", "audience", "length", "format", "persona", "clarity"],
        "element_set_size": 6,
    }


def test_missing_token_is_401(rubric_app: FastAPI) -> None:
    response = TestClient(rubric_app).get(URL)

    assert response.status_code == 401
    assert response.json()["error"]["code"] == "UNAUTHORIZED"


def test_rubric_not_loaded_is_503(client: TestClient) -> None:
    response = client.get(URL)

    assert response.status_code == 503
    assert response.json()["error"]["code"] == "RUBRIC_NOT_LOADED"
