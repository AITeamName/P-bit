"""에러 봉투·공통 스키마 테스트 (interfaces.md > 3.8 · 3.10).

코드 표는 문서를 읽지 않고 아래 기대 표와 대조한다. 문서가 바뀌면 이 표도 같이 고친다.
"""

import pytest
from fastapi.testclient import TestClient

from src.errors import ERROR_SPECS
from src.schemas.common import Language
from src.schemas.error import ErrorCode

RETRY_LATER = "지금은 분석이 어려워요. 잠시 후 다시 시도해주세요."
GENERIC = "지금은 분석이 어려워요."

# interfaces.md > 3.10 (code · HTTP · retryable) + user_message 문구 (KAN-86 결정 17)
EXPECTED: dict[str, tuple[int, bool, str]] = {
    "VALIDATION_ERROR": (400, False, GENERIC),
    "UNAUTHORIZED": (401, False, GENERIC),
    "UNSUPPORTED_DOMAIN": (400, False, GENERIC),
    "PROMPT_TOO_SHORT": (422, False, "프롬프트를 조금만 더 적어주세요."),
    "JUDGE_INVALID_JSON": (502, True, RETRY_LATER),
    "UPSTREAM_RATE_LIMIT": (429, True, RETRY_LATER),
    "RUBRIC_NOT_LOADED": (503, True, RETRY_LATER),
}

ENVELOPE_FIELDS = {"code", "message", "user_message", "retryable", "request_id", "rubric_version"}


def test_error_codes_match_contract() -> None:
    assert {code.value for code in ErrorCode} == set(EXPECTED)


def test_error_specs_match_contract() -> None:
    actual = {
        code.value: (spec.status, spec.retryable, spec.user_message)
        for code, spec in ERROR_SPECS.items()
    }

    assert actual == EXPECTED


@pytest.mark.parametrize("code", list(EXPECTED))
def test_api_error_becomes_envelope(client: TestClient, code: str) -> None:
    status, retryable, user_message = EXPECTED[code]

    response = client.get(f"/v1/_test/raise/{code}", headers={"X-Request-Id": "req-1"})

    assert response.status_code == status
    body = response.json()
    assert set(body) == {"error"}
    assert set(body["error"]) == ENVELOPE_FIELDS
    assert body["error"]["code"] == code
    assert body["error"]["retryable"] is retryable
    assert body["error"]["user_message"] == user_message
    assert body["error"]["request_id"] == "req-1"
    # 코드에 박힌 값이 아니라 설정 RUBRIC_VERSION에서 온다 (테스트 값 v0.0-test)
    assert body["error"]["rubric_version"] == "v0.0-test"
    assert body["error"]["message"] == ERROR_SPECS[ErrorCode(code)].message


def test_message_can_be_overridden(client: TestClient) -> None:
    response = client.get(
        "/v1/_test/raise/RUBRIC_NOT_LOADED", params={"message": "루브릭 버전 디렉터리가 없다"}
    )

    assert response.json()["error"]["message"] == "루브릭 버전 디렉터리가 없다"


def test_retry_after_header_when_given(client: TestClient) -> None:
    response = client.get("/v1/_test/raise/UPSTREAM_RATE_LIMIT", params={"retry_after": 30})

    assert response.status_code == 429
    assert response.headers["retry-after"] == "30"


@pytest.mark.parametrize("params", [{}, {"retry_after": 0}])
def test_no_retry_after_header_without_positive_value(
    client: TestClient, params: dict[str, int]
) -> None:
    response = client.get("/v1/_test/raise/UPSTREAM_RATE_LIMIT", params=params)

    assert "retry-after" not in response.headers


def test_meta_has_request_id_and_rubric_version(client: TestClient) -> None:
    response = client.get("/v1/_test/meta", headers={"X-Request-Id": "req-2"})

    assert response.json() == {"request_id": "req-2", "rubric_version": "v0.0-test"}


def test_language_allows_only_ko() -> None:
    assert [language.value for language in Language] == ["ko"]
    with pytest.raises(ValueError):
        Language("en")
