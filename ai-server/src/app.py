"""FastAPI 앱 생성.

`create_app`이 라우터를 붙여 FastAPI 앱을 만든다.
테스트는 이 함수로 앱을 직접 만들고, 실행용 앱 객체는 `src/main.py`에 둔다.
"""

from fastapi import FastAPI

from src.routers import health


def create_app() -> FastAPI:
    app = FastAPI(title="P-bit AI Server", version="0.1.0")
    app.include_router(health.router)
    return app
