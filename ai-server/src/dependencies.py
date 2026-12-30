"""라우터가 같이 쓰는 FastAPI 의존성.

- `get_rubric`: 앱 생성 때 읽은 루브릭. 읽지 못했으면 `503 RUBRIC_NOT_LOADED`
  (`docs/dev/specs/interfaces.md` > 3.10 · 3.12 · 3.13). 루브릭이 필요한 엔드포인트만 의존한다.
"""

from starlette.requests import Request

from src.errors import ApiError
from src.schemas.error import ErrorCode
from src.services.rubric import Rubric


def get_rubric(request: Request) -> Rubric:
    rubric: Rubric | None = request.app.state.rubric
    if rubric is None:
        raise ApiError(ErrorCode.RUBRIC_NOT_LOADED)
    return rubric
