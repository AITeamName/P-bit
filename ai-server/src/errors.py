"""에러 코드 표와 에러 응답 (interfaces.md > 3.10).

- 코드별 HTTP 상태·`retryable`·문구는 `ERROR_SPECS` 한 곳에만 둔다. 에러를 내는 곳은 코드만 고른다.
- `user_message`는 3.10에 있는 문장만 쓴다. `RUBRIC_NOT_LOADED`는 루브릭 없이 나가므로
  루브릭 파일이 아니라 여기에 둔다.
- `message`는 개발자용이다. 상황 설명만 덧붙이고 요청 본문 값은 넣지 않는다.
- FastAPI 기본 검증 에러(422)는 `400 VALIDATION_ERROR`로 바꾼다. 422는 `PROMPT_TOO_SHORT` 몫이다.
"""

from dataclasses import dataclass

from fastapi import FastAPI
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.requests import Request

from src.middleware import current_request_id
from src.schemas.error import ErrorBody, ErrorCode, ErrorResponse

RETRY_LATER = "지금은 분석이 어려워요. 잠시 후 다시 시도해주세요."
GENERIC = "지금은 분석이 어려워요."


@dataclass(frozen=True)
class ErrorSpec:
    status: int
    retryable: bool
    user_message: str
    message: str


ERROR_SPECS: dict[ErrorCode, ErrorSpec] = {
    ErrorCode.VALIDATION_ERROR: ErrorSpec(400, False, GENERIC, "요청이 계약과 다릅니다."),
    ErrorCode.UNAUTHORIZED: ErrorSpec(401, False, GENERIC, "내부 토큰 검증에 실패했습니다."),
    ErrorCode.UNSUPPORTED_DOMAIN: ErrorSpec(
        400, False, GENERIC, "고정 과제를 지원하지 않는 도메인입니다."
    ),
    ErrorCode.PROMPT_TOO_SHORT: ErrorSpec(
        422, False, "프롬프트를 조금만 더 적어주세요.", "프롬프트가 공백 제외 2자 미만입니다."
    ),
    ErrorCode.JUDGE_INVALID_JSON: ErrorSpec(
        502, True, RETRY_LATER, "판정기 응답을 JSON으로 해석하지 못했습니다."
    ),
    ErrorCode.UPSTREAM_RATE_LIMIT: ErrorSpec(
        429, True, RETRY_LATER, "LLM 쿼터 초과로 내부 재시도를 모두 소진했습니다."
    ),
    ErrorCode.RUBRIC_NOT_LOADED: ErrorSpec(503, True, RETRY_LATER, "루브릭이 로드되지 않았습니다."),
}


class ApiError(Exception):
    """계약에 있는 에러를 낼 때 던진다. 전역 처리기가 `error` 봉투로 바꾼다."""

    def __init__(
        self, code: ErrorCode, message: str | None = None, retry_after: int | None = None
    ) -> None:
        super().__init__(code.value)
        self.code = code
        self.message = message
        # 초 단위. 0보다 클 때만 `Retry-After` 헤더로 나간다 (UPSTREAM_RATE_LIMIT, 3.10)
        self.retry_after = retry_after


def error_response(
    rubric_version: str,
    code: ErrorCode,
    message: str | None = None,
    retry_after: int | None = None,
) -> JSONResponse:
    """`error` 봉투 응답을 만든다. 처리기와 미들웨어가 같이 쓴다."""
    spec = ERROR_SPECS[code]
    body = ErrorResponse(
        error=ErrorBody(
            code=code,
            message=message or spec.message,
            user_message=spec.user_message,
            retryable=spec.retryable,
            request_id=current_request_id(),
            rubric_version=rubric_version,
        )
    )
    headers = {"Retry-After": str(retry_after)} if retry_after and retry_after > 0 else None
    return JSONResponse(body.model_dump(mode="json"), status_code=spec.status, headers=headers)


async def api_error_handler(request: Request, exc: Exception) -> JSONResponse:
    assert isinstance(exc, ApiError)
    return error_response(
        request.app.state.settings.rubric_version, exc.code, exc.message, exc.retry_after
    )


async def validation_error_handler(request: Request, exc: Exception) -> JSONResponse:
    assert isinstance(exc, RequestValidationError)
    # 위치(loc)와 종류(type)만 남긴다. msg·input·ctx에는 받은 값이 섞일 수 있어 버린다
    problems = ", ".join(
        f"{'.'.join(str(part) for part in item['loc'])}({item['type']})" for item in exc.errors()
    )
    base = ERROR_SPECS[ErrorCode.VALIDATION_ERROR].message.rstrip(".")
    return error_response(
        request.app.state.settings.rubric_version,
        ErrorCode.VALIDATION_ERROR,
        f"{base}: {problems}",
    )


def register_error_handlers(app: FastAPI) -> None:
    app.add_exception_handler(ApiError, api_error_handler)
    app.add_exception_handler(RequestValidationError, validation_error_handler)
