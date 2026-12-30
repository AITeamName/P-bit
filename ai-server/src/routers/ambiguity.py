"""모호표현 검출 라우터 (`docs/dev/specs/interfaces.md` > 3.12).

LLM을 부르지 않는다. 검출은 `src/services/ambiguity.py`가 하고,
여기서는 응답 스키마로 바꾸기만 한다.
입력(`text`)은 로그에 남기지 않는다 (interfaces.md > 1.2).
"""

from typing import Annotated

from fastapi import APIRouter, Depends
from starlette.requests import Request

from src.dependencies import get_rubric
from src.schemas.ambiguity import (
    Ambiguity,
    AmbiguityCheckRequest,
    AmbiguityCheckResponse,
    AmbiguityHit,
)
from src.schemas.common import build_meta
from src.services.ambiguity import AmbiguityResult, detect
from src.services.rubric import Rubric

router = APIRouter(prefix="/v1", tags=["ambiguity"])


@router.post("/ambiguity/check")
async def check_ambiguity(
    body: AmbiguityCheckRequest,
    request: Request,
    rubric: Annotated[Rubric, Depends(get_rubric)],
) -> AmbiguityCheckResponse:
    # language는 검증만 한다. v1.0 사전은 ko 하나다
    result = detect(body.text, rubric.ambiguity)
    return AmbiguityCheckResponse(
        meta=build_meta(request), ambiguity=to_schema(result), clarity=result.clarity
    )


def to_schema(result: AmbiguityResult) -> Ambiguity:
    """검출 결과 → 응답 `ambiguity` (`/v1/analyze`·`fallback`도 같은 변환을 쓴다)."""
    return Ambiguity(
        hits=[
            AmbiguityHit(text=h.text, start=h.start, end=h.end, rule=h.rule) for h in result.hits
        ],
        matched_rules=list(result.matched_rules),
    )
