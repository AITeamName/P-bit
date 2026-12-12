"""P-bit 채점 서버 실행 진입점.

실행: 저장소 루트에서 `uv run --directory ai-server uvicorn src.main:app --reload --port 8001`
앱 생성(라우터 등록 등)은 `src/app.py`의 `create_app`에서 한다.
"""

from src.app import create_app

app = create_app()
