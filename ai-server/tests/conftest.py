"""공용 fixture.

테스트는 `src.main`을 import하지 않고 `create_app`으로 앱을 직접 만든다.
"""

import pytest
from fastapi.testclient import TestClient

from src.app import create_app


@pytest.fixture
def client() -> TestClient:
    return TestClient(create_app())
