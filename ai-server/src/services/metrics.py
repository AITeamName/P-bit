"""충족률·레벨 게이트: 요소 판정 결과와 루브릭만으로 계산하는 순수 함수 (LLM 호출 없음).

- 충족률 계산·반올림: `docs/dev/llm/model-design.md` > 1.4
- 레벨 게이트 임계값: 같은 문서 1.5 (`ko/levels.yaml`)
- 판정 실패(`degraded`)면 값을 만들지 않는다: 같은 문서 1.10
- 도메인으로 나누지 않는다. v1.0 임계값은 `default` 하나뿐이다.
  `기타` 도메인은 MVP에서 제외됐다 (1.8).
- 응답 필드(`level_label`·`mutable`·`"4/6"` 표기) 조립은 `/v1/analyze`에서 한다.
"""

from collections.abc import Mapping
from dataclasses import dataclass
from decimal import ROUND_HALF_UP, Decimal

from src.services.rubric import Rubric

RATE_QUANTUM = Decimal("0.001")  # 소수 셋째 자리까지 (1.4)


@dataclass(frozen=True)
class Fulfillment:
    """형식 요소 충족 수와 충족률. `degraded`면 둘 다 `None`."""

    fulfilled_count: int | None
    fulfillment_rate: float | None


def compute_fulfillment(present: Mapping[str, bool] | None, rubric: Rubric) -> Fulfillment:
    """요소별 충족 여부(`{요소 key: bool}`)로 충족 수와 충족률을 계산한다.

    - `present`가 `None`이면 판정 실패(`degraded`)로 보고 값을 비운다.
    - 요소 key가 `rubric.element_keys`와 다르면(빠짐·추가) `ValueError`. 호출하는 코드의 오류다.
    - 충족률 = 충족 수 / `element_set_size`, 넷째 자리에서 사사오입해 셋째 자리까지 남긴다.
    """
    if present is None:
        return Fulfillment(fulfilled_count=None, fulfillment_rate=None)

    expected = set(rubric.element_keys)
    actual = set(present)
    if actual != expected:
        raise ValueError(
            f"요소 key가 루브릭과 다르다: 빠짐 {sorted(expected - actual)}, "
            f"추가 {sorted(actual - expected)}"
        )

    count = sum(1 for value in present.values() if value)
    # float 나눗셈은 표현 오차로 반올림 경계가 흔들린다. Decimal로 나누고 자른다
    rate = (Decimal(count) / Decimal(rubric.structure.element_set_size)).quantize(
        RATE_QUANTUM, rounding=ROUND_HALF_UP
    )
    return Fulfillment(fulfilled_count=count, fulfillment_rate=float(rate))
