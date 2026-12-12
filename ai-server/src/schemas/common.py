"""여러 엔드포인트가 같이 쓰는 스키마 (interfaces.md > 3.8).

- `Language`: 요청 `language` 열거형. 모르는 값은 `400 VALIDATION_ERROR`가 된다.
- `Meta`: 모든 성공 응답 `meta`에 공통인 필드. 엔드포인트별 필드는 이 모델을 상속해 늘린다.
"""

from enum import StrEnum

from pydantic import BaseModel
from starlette.requests import Request

from src.middleware import current_request_id


class Language(StrEnum):
    KO = "ko"


class Meta(BaseModel):
    request_id: str
    rubric_version: str


def build_meta(request: Request) -> Meta:
    """처리 중인 요청의 `meta`. `request_id`는 `X-Request-Id`, `rubric_version`은 설정값이다."""
    return Meta(
        request_id=current_request_id(),
        rubric_version=request.app.state.settings.rubric_version,
    )
