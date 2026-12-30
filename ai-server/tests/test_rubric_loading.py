"""앱 생성 시 루브릭 로드 테스트 (interfaces.md > 3.10 `RUBRIC_NOT_LOADED`, model-design.md > 4.1).

- `create_app`이 `RUBRIC_VERSION` 루브릭을 읽는다. 실패해도 앱은 뜨고 `/health`는 200이다.
- 루브릭이 필요한 엔드포인트는 `get_rubric` 의존성으로 `503 RUBRIC_NOT_LOADED`를 낸다.
- 확인은 conftest의 테스트용 라우트 `/v1/_test/rubric`으로 한다.
"""

import logging
import shutil
from collections.abc import Callable
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from src.app import create_app
from src.config import Settings
from src.services.rubric import RUBRIC_ROOT

MakeClient = Callable[[Settings, Path], TestClient]


def test_loaded_rubric_is_served(rubric_client: TestClient) -> None:
    response = rubric_client.get("/v1/_test/rubric")

    assert response.status_code == 200
    assert response.json() == {"rubric_version": "v1.0"}


def test_missing_rubric_returns_503(client: TestClient) -> None:
    # 기본 fixture의 RUBRIC_VERSION(v0.0-test)은 디렉터리가 없다
    response = client.get("/v1/_test/rubric", headers={"X-Request-Id": "req-503"})

    assert response.status_code == 503
    error = response.json()["error"]
    assert error["code"] == "RUBRIC_NOT_LOADED"
    assert error["retryable"] is True
    assert error["request_id"] == "req-503"
    assert error["rubric_version"] == "v0.0-test"


def test_health_stays_ok_without_rubric(anon_client: TestClient) -> None:
    assert anon_client.get("/health").status_code == 200


def test_routes_without_rubric_still_work(client: TestClient) -> None:
    # 루브릭에 의존하지 않는 엔드포인트는 막지 않는다
    assert client.get("/v1/_test/meta").status_code == 200


def test_load_failure_is_logged(settings: Settings, caplog: pytest.LogCaptureFixture) -> None:
    with caplog.at_level(logging.ERROR):
        create_app(settings)

    messages = [r.getMessage() for r in caplog.records if r.levelno == logging.ERROR]
    assert any(settings.rubric_version in message for message in messages)


def test_rubric_root_can_be_given(
    rubric_settings: Settings, tmp_path: Path, make_client: MakeClient
) -> None:
    # 테스트용 루브릭 경로는 인자로 넘긴다 (환경변수를 늘리지 않는다)
    shutil.copytree(RUBRIC_ROOT / "v1.0", tmp_path / "v1.0")

    assert make_client(rubric_settings, tmp_path).get("/v1/_test/rubric").status_code == 200


def test_broken_rubric_returns_503(
    rubric_settings: Settings, tmp_path: Path, make_client: MakeClient
) -> None:
    shutil.copytree(RUBRIC_ROOT / "v1.0", tmp_path / "v1.0")
    (tmp_path / "v1.0" / "ko" / "ambiguity.yaml").write_text("categories: [\n", encoding="utf-8")

    assert make_client(rubric_settings, tmp_path).get("/v1/_test/rubric").status_code == 503
