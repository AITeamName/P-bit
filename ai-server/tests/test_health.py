"""헬스체크 테스트: Nginx·Docker가 토큰 없이 호출할 수 있어야 한다 (interfaces.md > 3.2)."""

from fastapi.testclient import TestClient

from src.main import app

client = TestClient(app)


def test_health_returns_ok_without_internal_token() -> None:
    # X-Internal-Token 등 헤더 없이 호출한다
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}
