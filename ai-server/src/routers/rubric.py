"""루브릭 버전 조회 라우터 (`docs/dev/specs/interfaces.md` > 3.13).

판정하지 않는 엔드포인트라 루브릭 동결 기준이 아니다 (`docs/dev/llm/model-design.md` > 4.1).
"""

from typing import Annotated

from fastapi import APIRouter, Depends
from starlette.requests import Request

from src.dependencies import get_rubric
from src.schemas.rubric import RubricVersionResponse
from src.services.rubric import Rubric

router = APIRouter(prefix="/v1", tags=["rubric"])


@router.get("/rubric/version")
async def rubric_version(
    request: Request, rubric: Annotated[Rubric, Depends(get_rubric)]
) -> RubricVersionResponse:
    return RubricVersionResponse(
        # 로더가 디렉터리 이름과 structure.yaml의 rubric_version이 같은지 확인했다
        rubric_version=request.app.state.settings.rubric_version,
        elements=list(rubric.element_keys),
        element_set_size=rubric.structure.element_set_size,
    )
