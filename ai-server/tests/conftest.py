"""공용 fixture.

테스트는 `src.main`을 import하지 않고 `create_app`으로 앱을 직접 만든다.
설정은 셸 환경변수·`.env` 대신 아래 테스트 값으로 넣는다.
"""

import pytest
from fastapi.testclient import TestClient

from src.app import create_app
from src.config import Settings, load_settings

# 실제와 다른 값을 써서, 응답의 값이 코드가 아니라 설정에서 왔음을 확인한다
TEST_INTERNAL_TOKEN = "test-internal-token"
TEST_RUBRIC_VERSION = "v0.0-test"


@pytest.fixture
def settings() -> Settings:
    return load_settings(
        _env_file=None,
        ai_internal_token=TEST_INTERNAL_TOKEN,
        rubric_version=TEST_RUBRIC_VERSION,
        log_level="INFO",
    )


@pytest.fixture
def client(settings: Settings) -> TestClient:
    return TestClient(create_app(settings))
