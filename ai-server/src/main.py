"""P-bit 채점 서버 진입점.

실행: 저장소 루트에서 `uv run --directory ai-server uvicorn src.main:app --reload --port 8001`
라우터는 `src/routers/`에 두고 여기서 등록한다.
"""

from fastapi import FastAPI

from src.routers import health

app = FastAPI(title="P-bit AI Server", version="0.1.0")

app.include_router(health.router)
