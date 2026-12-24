"""에러 봉투 (interfaces.md > 3.10).

성공은 도메인 객체를 그대로, 실패는 `{"error": {...}}` 봉투로 응답한다 (3.8).
`fallback`은 `502 JUDGE_INVALID_JSON`을 내는 LLM 판정 구현에서 추가한다.
"""

from enum import StrEnum

from pydantic import BaseModel


class ErrorCode(StrEnum):
    VALIDATION_ERROR = "VALIDATION_ERROR"
    UNAUTHORIZED = "UNAUTHORIZED"
    UNSUPPORTED_DOMAIN = "UNSUPPORTED_DOMAIN"
    PROMPT_TOO_SHORT = "PROMPT_TOO_SHORT"
    JUDGE_INVALID_JSON = "JUDGE_INVALID_JSON"
    UPSTREAM_RATE_LIMIT = "UPSTREAM_RATE_LIMIT"
    RUBRIC_NOT_LOADED = "RUBRIC_NOT_LOADED"


class ErrorBody(BaseModel):
    code: ErrorCode
    # 개발자용. Spring 로그에만 남는다. 요청 본문 값(prompt_text 등)을 담지 않는다
    message: str
    # 그대로 화면에 띄워도 되는 문구 (카피 가드레일 적용)
    user_message: str
    retryable: bool
    request_id: str
    rubric_version: str


class ErrorResponse(BaseModel):
    error: ErrorBody
