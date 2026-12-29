"""충족률·레벨 게이트 테스트.

실제 `prompts/rubric/v1.0/`으로 경계값을 확인한다.
요소 수·임계값을 바꾼 루브릭은 v1.0을 메모리에서 고쳐 만든다 (루브릭 파일을 만들지 않는다).
"""

from typing import Any

import pytest

from src.services.metrics import Fulfillment, LevelGate, compute_fulfillment, gate_level
from src.services.rubric import Rubric, load_rubric

VERSION = "v1.0"


@pytest.fixture(scope="module")
def rubric() -> Rubric:
    return load_rubric(VERSION)


def _present(rubric: Rubric, count: int) -> dict[str, bool]:
    """요소 key 앞에서부터 `count`개를 충족으로 둔 판정 맵."""
    return {key: index < count for index, key in enumerate(rubric.element_keys)}


def _with_llm_elements(rubric: Rubric, size: int) -> Rubric:
    """v1.0에서 요소를 `size`개(모두 judge: llm)로 바꾼 루브릭. 로더와 같은 검증을 거친다."""
    data: dict[str, Any] = rubric.model_dump()
    keys = [f"element_{index}" for index in range(size)]
    structure = data["structure"]
    structure["element_set_size"] = size
    structure["elements"] = [{"key": key, "question": key, "judge": "llm"} for key in keys]
    structure["probe_priority"] = keys
    structure["attribute_map"] = {}
    return Rubric.model_validate(data)


# --- 충족률 ---


@pytest.mark.parametrize(
    ("count", "rate"),
    [(0, 0.0), (1, 0.167), (2, 0.333), (3, 0.5), (4, 0.667), (5, 0.833), (6, 1.0)],
)
def test_fulfillment_by_count(rubric: Rubric, count: int, rate: float) -> None:
    result = compute_fulfillment(_present(rubric, count), rubric)

    assert result == Fulfillment(fulfilled_count=count, fulfillment_rate=rate)


def test_fulfillment_counts_only_number_of_elements(rubric: Rubric) -> None:
    # 어느 요소가 채워졌는지는 상관없다. 코드가 정하는 clarity도 같은 bool로 센다
    present = {key: key in {"persona", "clarity"} for key in rubric.element_keys}

    assert compute_fulfillment(present, rubric) == compute_fulfillment(_present(rubric, 2), rubric)


def test_fulfillment_rate_rounds_half_up(rubric: Rubric) -> None:
    # 1/16 = 0.0625. 사사오입이면 0.063 (내장 round()는 0.062)
    sixteen = _with_llm_elements(rubric, 16)

    result = compute_fulfillment(_present(sixteen, 1), sixteen)

    assert result == Fulfillment(fulfilled_count=1, fulfillment_rate=0.063)


def test_fulfillment_degraded_is_empty(rubric: Rubric) -> None:
    assert compute_fulfillment(None, rubric) == Fulfillment(
        fulfilled_count=None, fulfillment_rate=None
    )


def test_fulfillment_rejects_missing_key(rubric: Rubric) -> None:
    present = _present(rubric, 2)
    del present["clarity"]

    with pytest.raises(ValueError, match="clarity"):
        compute_fulfillment(present, rubric)


def test_fulfillment_rejects_extra_key(rubric: Rubric) -> None:
    # 보조 라벨(aux_labels)도 요소가 아니다
    present = _present(rubric, 2) | {"priority": True}

    with pytest.raises(ValueError, match="priority"):
        compute_fulfillment(present, rubric)


# --- 레벨 게이트 ---


@pytest.mark.parametrize(
    ("count", "level", "next_min"),
    [
        (0, "beginner", 2),
        (1, "beginner", 2),
        (2, "intermediate", 4),
        (3, "intermediate", 4),
        (4, "advanced", None),
        (5, "advanced", None),
        (6, "advanced", None),
    ],
)
def test_gate_by_count(rubric: Rubric, count: int, level: str, next_min: int | None) -> None:
    result = gate_level(count, rubric)

    assert result == LevelGate(measured_level=level, next_level_min_count=next_min)


def test_gate_degraded_is_empty(rubric: Rubric) -> None:
    assert gate_level(None, rubric) == LevelGate(measured_level=None, next_level_min_count=None)


def test_degraded_fulfillment_gives_empty_level(rubric: Rubric) -> None:
    # 판정 실패 흐름: 충족률이 비면 레벨도 비어 있다 (model-design.md 1.10)
    fulfillment = compute_fulfillment(None, rubric)

    assert gate_level(fulfillment.fulfilled_count, rubric) == LevelGate(
        measured_level=None, next_level_min_count=None
    )


@pytest.mark.parametrize("count", [-1, 7])
def test_gate_rejects_count_out_of_range(rubric: Rubric, count: int) -> None:
    with pytest.raises(ValueError, match=str(count)):
        gate_level(count, rubric)


def test_gate_follows_rubric_thresholds(rubric: Rubric) -> None:
    # 임계값을 0 / 3 / 5로 올리면 같은 충족 수의 레벨이 내려간다 (코드에 임계값 없음)
    data: dict[str, Any] = rubric.model_dump()
    data["levels"]["thresholds"]["default"] = {"beginner": 0, "intermediate": 3, "advanced": 5}
    shifted = Rubric.model_validate(data)

    assert gate_level(2, rubric) == LevelGate(measured_level="intermediate", next_level_min_count=4)
    assert gate_level(2, shifted) == LevelGate(measured_level="beginner", next_level_min_count=3)
    assert gate_level(4, shifted) == LevelGate(
        measured_level="intermediate", next_level_min_count=5
    )
