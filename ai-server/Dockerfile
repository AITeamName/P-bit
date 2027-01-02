# AI 서버(FastAPI) 컨테이너 이미지
# 빌드: 저장소 루트에서 `docker build -t pbit-ai ai-server` (빌드 위치는 ai-server/)
# 비밀값(LLM_API_KEY, AI_INTERNAL_TOKEN)과 RUBRIC_VERSION은 넣지 않는다. 실행할 때 환경변수로 받는다 (docs/ops/env.md 2절)

# 1단계: uv.lock에 고정된 실행용 패키지만 설치한다 (개발 도구 제외)
# 실행 단계와 같은 베이스 이미지를 써서 .venv가 가리키는 Python을 같게 한다
FROM python:3.12-slim-trixie AS build
COPY --from=ghcr.io/astral-sh/uv:0.11.1 /uv /bin/uv
WORKDIR /app
ENV UV_COMPILE_BYTECODE=1 UV_LINK_MODE=copy UV_PYTHON_DOWNLOADS=never
COPY pyproject.toml uv.lock ./
RUN uv sync --locked --no-dev

# 2단계: 실행에 필요한 것만 담는다 (uv·빌드 캐시 없음)
FROM python:3.12-slim-trixie
WORKDIR /app
RUN useradd --system --uid 1001 app
COPY --from=build /app/.venv ./.venv
COPY src ./src
COPY prompts ./prompts
# 실행 사용자는 /app/src에 쓸 수 없으므로 바이트코드를 미리 만든다
RUN python -m compileall -q src
ENV PATH="/app/.venv/bin:$PATH" PYTHONUNBUFFERED=1
USER app
EXPOSE 8001
# 워커 1개: Idempotency-Key 캐시가 프로세스 메모리에 있어 워커가 여러 개면 중복 요청을 막지 못한다
CMD ["uvicorn", "src.main:app", "--host", "0.0.0.0", "--port", "8001", "--workers", "1"]
