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


@dataclass(frozen=True)
class LevelGate:
    """측정 레벨과 다음 레벨 기준(충족 요소 수). `degraded`면 둘 다 `None`."""

    measured_level: str | None
    next_level_min_count: int | None  # 최고 레벨이면 None (1.5)


def gate_level(fulfilled_count: int | None, rubric: Rubric) -> LevelGate:
    """되묻기 전 충족 수로 레벨을 정한다 (1.5 게이트).

    - `fulfilled_count`가 `None`이면 판정 실패(`degraded`)로 보고 값을 비운다.
    - `0`~`element_set_size` 밖이면 `ValueError`. 호출하는 코드의 오류다.
    - 반올림한 비율이 아니라 충족 수를 레벨 임계값(충족 요소 수 하한)과 비교한다 (1.4).
    - `levels.order`에서 임계값 ≤ 충족 수인 가장 높은 레벨을 고른다.
      최하위 레벨 임계값이 0임을 로더가 보장하므로 레벨은 항상 정해진다.
    - 다음 레벨 기준은 바로 위 레벨의 임계값이다. 최고 레벨이면 `None`.
    """
    if fulfilled_count is None:
        return LevelGate(measured_level=None, next_level_min_count=None)

    size = rubric.structure.element_set_size
    if not 0 <= fulfilled_count <= size:
        raise ValueError(f"충족 수 {fulfilled_count}이 0~{size} 범위 밖이다")

    order = rubric.structure.levels.order
    thresholds = rubric.levels.thresholds.default
    index = max(i for i, level in enumerate(order) if thresholds[level] <= fulfilled_count)
    next_min = thresholds[order[index + 1]] if index + 1 < len(order) else None
    return LevelGate(measured_level=order[index], next_level_min_count=next_min)
