"""앱 생성 스모크 테스트: 앱이 만들어지고 라우팅이 동작하는지 확인한다."""

from fastapi.testclient import TestClient


def test_openapi_schema_is_served(client: TestClient) -> None:
    response = client.get("/openapi.json")

    assert response.status_code == 200
    assert response.json()["info"]["title"] == "P-bit AI Server"
