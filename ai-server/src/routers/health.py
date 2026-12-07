"""헬스체크 라우터.

Nginx·Docker 헬스체크가 부르는 프로세스 생존 확인용이다.
`X-Internal-Token` 없이 허용한다 (`docs/dev/specs/interfaces.md` > 3.2).
"""

from fastapi import APIRouter

router = APIRouter(tags=["health"])


@router.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}
