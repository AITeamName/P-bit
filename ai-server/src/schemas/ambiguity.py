"""모호표현 검출 스키마 (interfaces.md > 3.12).

- `AmbiguityRule`: 검출 규칙의 카테고리 키. 응답 `hits[].rule` 값이자 모호표현 사전의 카테고리 키다.
- `Ambiguity`: `hits`·`matched_rules`. 3.12 `hits` 규칙을 따르는 세 응답
  (`/v1/ambiguity/check`, `/v1/analyze`의 `ambiguity`, 에러 `fallback.ambiguity`)이 같이 쓴다.
- 요청의 모르는 필드는 무시한다 (3.8: 필드 추가는 하위 호환).
"""

from enum import StrEnum

from pydantic import BaseModel, Field

from src.schemas.common import Language, Meta


class AmbiguityRule(StrEnum):
    DELEGATION = "delegation"
    VAGUE_QUANTITY = "vague_quantity"
    HEDGE = "hedge"
    VAGUE_QUALITY = "vague_quality"
    VAGUE_REFERENCE = "vague_reference"


class AmbiguityHit(BaseModel):
    text: str  # 원문[start:end]
    start: int  # 코드포인트 기준 (3.8)
    end: int  # 포함하지 않는다
    rule: AmbiguityRule


class Ambiguity(BaseModel):
    hits: list[AmbiguityHit]  # start 오름차순
    matched_rules: list[AmbiguityRule]  # hits에 처음 나온 순서, 중복 없음


class AmbiguityCheckRequest(BaseModel):
    text: str = Field(min_length=1, max_length=4000)
    language: Language


class AmbiguityCheckResponse(BaseModel):
    meta: Meta
    ambiguity: Ambiguity
    clarity: bool
