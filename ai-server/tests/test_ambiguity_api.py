"""`POST /v1/ambiguity/check` 테스트 (interfaces.md > 3.12).

검출 규칙 자체는 `test_ambiguity.py`에서 확인한다. 여기서는 계약(요청·응답 형식, 에러, 헤더)을 본다.
"""

import logging
import uuid

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

URL = "/v1/ambiguity/check"
MARKER = "원문표식-7Q2X"  # 에러 응답·로그에 입력이 새는지 찾는 문자열


def test_contract_example(rubric_client: TestClient) -> None:
    # 3.12 Response (200) 예시 그대로
    response = rubric_client.post(
        URL, json={"text": "적당히 짧게", "language": "ko"}, headers={"X-Request-Id": "req-1"}
    )

    assert response.status_code == 200
    assert response.json() == {
        "meta": {"request_id": "req-1", "rubric_version": "v1.0"},
        "ambiguity": {
            "hits": [
                {"text": "적당히", "start": 0, "end": 3, "rule": "delegation"},
                {"text": "짧게", "start": 4, "end": 6, "rule": "vague_quantity"},
            ],
            "matched_rules": ["delegation", "vague_quantity"],
        },
        "clarity": False,
    }


def test_request_id_is_generated_without_header(rubric_client: TestClient) -> None:
    # X-Request-Id가 없으면 미들웨어가 UUID4를 만든다 (interfaces.md 5.1)
    response = rubric_client.post(URL, json={"text": "이거 요약해줘", "language": "ko"})

    assert uuid.UUID(response.json()["meta"]["request_id"]).version == 4


@pytest.mark.parametrize(
    "text",
    [
        "가" * 4000,  # 상한
        "가",  # 하한. PROMPT_TOO_SHORT는 적용하지 않는다
        "   ",  # 공백만 있어도 정상 (검출 없음)
    ],
    ids=["4000자", "1자", "공백만"],
)
def test_accepts_text_in_range(rubric_client: TestClient, text: str) -> None:
    response = rubric_client.post(URL, json={"text": text, "language": "ko"})

    assert response.status_code == 200
    assert response.json()["ambiguity"] == {"hits": [], "matched_rules": []}
    assert response.json()["clarity"] is True


def test_unknown_field_is_ignored(rubric_client: TestClient) -> None:
    response = rubric_client.post(URL, json={"text": "이거", "language": "ko", "channel": "web"})

    assert response.status_code == 200


@pytest.mark.parametrize(
    "body",
    [
        {"text": "", "language": "ko"},
        {"text": "가" * 4001, "language": "ko"},
        {"text": "이거", "language": "en"},
        {"language": "ko"},
        {"text": "이거"},
    ],
    ids=["빈 text", "4001자", "모르는 language", "text 누락", "language 누락"],
)
def test_invalid_request_is_400(rubric_client: TestClient, body: dict[str, str]) -> None:
    response = rubric_client.post(URL, json=body)

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "VALIDATION_ERROR"


def test_input_is_not_echoed_in_error_or_logs(
    rubric_client: TestClient, caplog: pytest.LogCaptureFixture
) -> None:
    with caplog.at_level(logging.DEBUG):
        too_long = rubric_client.post(URL, json={"text": MARKER * 1000, "language": "ko"})
        bad_enum = rubric_client.post(URL, json={"text": MARKER, "language": "en"})

    assert too_long.status_code == bad_enum.status_code == 400
    assert MARKER not in too_long.text
    assert MARKER not in bad_enum.text
    assert MARKER not in caplog.text


def test_input_is_not_logged_on_success(
    rubric_client: TestClient, caplog: pytest.LogCaptureFixture
) -> None:
    with caplog.at_level(logging.DEBUG):
        response = rubric_client.post(URL, json={"text": f"{MARKER} 적당히", "language": "ko"})

    assert response.status_code == 200
    assert MARKER not in caplog.text


def test_missing_token_is_401(rubric_app: FastAPI) -> None:
    response = TestClient(rubric_app).post(URL, json={"text": "이거", "language": "ko"})

    assert response.status_code == 401
    assert response.json()["error"]["code"] == "UNAUTHORIZED"


def test_rubric_not_loaded_is_503(client: TestClient) -> None:
    response = client.post(URL, json={"text": "이거", "language": "ko"})

    assert response.status_code == 503
    assert response.json()["error"]["code"] == "RUBRIC_NOT_LOADED"
