"""앱 생성 스모크 테스트: 앱이 import되고 라우팅이 동작하는지 확인한다."""

from fastapi.testclient import TestClient

from src.main import app

client = TestClient(app)


def test_openapi_schema_is_served() -> None:
    response = client.get("/openapi.json")

    assert response.status_code == 200
    assert response.json()["info"]["title"] == "P-bit AI Server"
