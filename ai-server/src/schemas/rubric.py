"""루브릭 버전 조회 스키마 (interfaces.md > 3.13).

응답에 `meta`가 없다. 판정 질문·판정 주체는 담지 않는다.
"""

from pydantic import BaseModel


class RubricVersionResponse(BaseModel):
    rubric_version: str  # /v1/analyze 응답 meta.rubric_version과 같은 값
    elements: list[str]  # 요소 key, structure.yaml 정의 순서 (model-design.md 4.3)
    element_set_size: int
