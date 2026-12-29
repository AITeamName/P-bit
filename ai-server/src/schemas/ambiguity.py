"""모호표현 검출 스키마 (interfaces.md > 3.12).

- `AmbiguityRule`: 검출 규칙의 카테고리 키. 응답 `hits[].rule` 값이자 모호표현 사전의 카테고리 키다.
"""

from enum import StrEnum


class AmbiguityRule(StrEnum):
    DELEGATION = "delegation"
    VAGUE_QUANTITY = "vague_quantity"
    HEDGE = "hedge"
    VAGUE_QUALITY = "vague_quality"
    VAGUE_REFERENCE = "vague_reference"
