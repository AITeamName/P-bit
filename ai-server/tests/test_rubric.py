"""루브릭 로더 테스트.

실제 `prompts/rubric/v1.0/`을 읽는 경우와, 그 복사본을 한 곳씩 망가뜨린 경우를 확인한다.
망가뜨린 복사본은 테스트마다 임시 디렉터리에 만든다 (저장소에 잘못된 루브릭 fixture를 두지 않는다).
"""

import re
import shutil
from collections.abc import Callable
from pathlib import Path
from typing import Any

import pytest
import yaml
from pydantic import ValidationError

from src.schemas.ambiguity import AmbiguityRule
from src.services.rubric import (
    AMBIGUITY_FILE,
    LEVELS_FILE,
    RUBRIC_ROOT,
    STRUCTURE_FILE,
    RubricLoadError,
    load_rubric,
)

VERSION = "v1.0"

Mutation = Callable[[dict[str, Any]], None]


@pytest.fixture
def rubric_root(tmp_path: Path) -> Path:
    """실제 v1.0을 임시 루트로 복사해 돌려준다."""
    shutil.copytree(RUBRIC_ROOT / VERSION, tmp_path / VERSION)
    return tmp_path


def _edit(root: Path, relative: Path, mutate: Mutation) -> None:
    path = root / VERSION / relative
    data = yaml.safe_load(path.read_text(encoding="utf-8"))
    mutate(data)
    path.write_text(yaml.safe_dump(data, allow_unicode=True, sort_keys=False), encoding="utf-8")


# --- 실제 v1.0 ---


def test_load_v1_0() -> None:
    rubric = load_rubric(VERSION)

    # 요소 key는 model-design.md 4.3 정의 순서
    assert rubric.element_keys == ("purpose", "audience", "length", "format", "persona", "clarity")
    assert rubric.structure.rubric_version == VERSION
    assert rubric.structure.element_set_size == 6
    assert rubric.structure.levels.order == ("beginner", "intermediate", "advanced")
    assert rubric.structure.levels.gate_basis == "axis1_fulfillment"
    assert rubric.levels.thresholds.default == {"beginner": 0, "intermediate": 2, "advanced": 4}
    assert rubric.structure.attribute_map["information_volume"] == "length"
    assert rubric.structure.attribute_map["tone"] is None


def test_load_v1_0_ambiguity() -> None:
    ambiguity = load_rubric(VERSION).ambiguity

    # 카테고리 키는 응답 hits[].rule 값이다 (interfaces.md 3.12)
    assert set(ambiguity.categories) == set(AmbiguityRule)
    assert ambiguity.categories[AmbiguityRule.DELEGATION].weight == "high"
    assert ambiguity.categories[AmbiguityRule.VAGUE_REFERENCE].weight == "low"
    assert "적당히" in ambiguity.categories[AmbiguityRule.DELEGATION].terms

    # exception·cancel_patterns는 vague_quantity에만 있다 (model-design.md 6.1)
    quantity = ambiguity.categories[AmbiguityRule.VAGUE_QUANTITY]
    assert quantity.exception == ("핵심만 간단하게",)
    assert len(quantity.cancel_patterns) == 2
    assert ambiguity.categories[AmbiguityRule.HEDGE].exception == ()
    assert ambiguity.categories[AmbiguityRule.HEDGE].cancel_patterns == ()

    assert [pattern.category for pattern in ambiguity.patterns] == [
        AmbiguityRule.VAGUE_QUANTITY,
        AmbiguityRule.HEDGE,
        AmbiguityRule.DELEGATION,
        AmbiguityRule.VAGUE_QUANTITY,
    ]


def test_ambiguity_regexes_are_compiled_with_multiline() -> None:
    ambiguity = load_rubric(VERSION).ambiguity
    regexes = [pattern.regex for pattern in ambiguity.patterns]
    regexes += list(ambiguity.categories[AmbiguityRule.VAGUE_QUANTITY].cancel_patterns)

    # 정규식은 re.MULTILINE만 켠다 (model-design.md 6.3)
    assert all(isinstance(regex, re.Pattern) for regex in regexes)
    assert all(regex.flags & re.MULTILINE for regex in regexes)
    assert not any(regex.flags & (re.IGNORECASE | re.DOTALL | re.VERBOSE) for regex in regexes)


def test_loaded_rubric_is_read_only() -> None:
    rubric = load_rubric(VERSION)

    with pytest.raises(ValidationError):
        rubric.structure.element_set_size = 7  # type: ignore[misc]


def test_other_files_in_version_dir_are_ignored(rubric_root: Path) -> None:
    # 다른 작업이 같은 버전 디렉터리에 추가하는 파일 (예: 모호표현 사전)
    (rubric_root / VERSION / "ko" / "ambiguity.yaml").write_text(
        "categories: {}\n", encoding="utf-8"
    )

    assert load_rubric(VERSION, root=rubric_root).element_keys[0] == "purpose"


# --- 형식·교차 검증 실패 ---


def _set(*path: str | int, value: Any) -> Mutation:
    """중첩 경로의 값을 바꾸는 mutation을 만든다."""

    def mutate(data: dict[str, Any]) -> None:
        target: Any = data
        for step in path[:-1]:
            target = target[step]
        target[path[-1]] = value

    return mutate


def _rename_level(data: dict[str, Any]) -> None:
    table = data["thresholds"]["default"]
    table["expert"] = table.pop("advanced")


def _rename_category(data: dict[str, Any]) -> None:
    categories = data["categories"]
    categories["vague_tone"] = categories.pop("vague_reference")


def _drop_hedge_category(data: dict[str, Any]) -> None:
    # 계약에는 있는 키지만 사전에서 빠짐 → hedge 패턴이 가리킬 카테고리가 없다
    del data["categories"]["hedge"]


INVALID_CASES: list[tuple[str, Path, Mutation]] = [
    ("요소 수와 element_set_size 불일치", STRUCTURE_FILE, _set("element_set_size", value=5)),
    ("요소 key 중복", STRUCTURE_FILE, _set("elements", 1, "key", value="purpose")),
    ("judge 값 오류", STRUCTURE_FILE, _set("elements", 0, "judge", value="human")),
    (
        "probe_priority 중복",
        STRUCTURE_FILE,
        _set("probe_priority", value=["purpose", "purpose", "audience", "format", "length"]),
    ),
    (
        "probe_priority에 없는 요소",
        STRUCTURE_FILE,
        _set("probe_priority", value=["purpose", "audience", "format", "length", "tone"]),
    ),
    (
        "probe_priority에 코드 판정 요소(clarity)",
        STRUCTURE_FILE,
        _set(
            "probe_priority",
            value=["purpose", "audience", "format", "length", "persona", "clarity"],
        ),
    ),
    (
        "probe_priority에 LLM 판정 요소 누락",
        STRUCTURE_FILE,
        _set("probe_priority", value=["purpose", "audience", "format", "length"]),
    ),
    (
        "attribute_map 대상이 요소 key도 null도 아님",
        STRUCTURE_FILE,
        _set("attribute_map", "tone", value="voice"),
    ),
    ("정의하지 않은 키", STRUCTURE_FILE, _set("unknown_key", value=1)),
    ("rubric_version과 디렉터리 이름 불일치", STRUCTURE_FILE, _set("rubric_version", value="v9.9")),
    ("임계값 레벨 키와 levels.order 불일치", LEVELS_FILE, _rename_level),
    (
        "임계값이 오름차순 아님",
        LEVELS_FILE,
        _set("thresholds", "default", value={"beginner": 0, "intermediate": 4, "advanced": 2}),
    ),
    ("최하위 임계값이 0이 아님", LEVELS_FILE, _set("thresholds", "default", "beginner", value=1)),
    (
        "최상위 임계값이 element_set_size보다 큼",
        LEVELS_FILE,
        _set("thresholds", "default", "advanced", value=7),
    ),
    ("모호표현 카테고리 키가 계약에 없음", AMBIGUITY_FILE, _rename_category),
    ("weight 값 오류", AMBIGUITY_FILE, _set("categories", "hedge", "weight", value="medium")),
    ("terms 비어 있음", AMBIGUITY_FILE, _set("categories", "hedge", "terms", value=[])),
    ("term이 빈 문자열", AMBIGUITY_FILE, _set("categories", "hedge", "terms", 0, value="")),
    (
        "exception이 빈 문자열",
        AMBIGUITY_FILE,
        _set("categories", "vague_quantity", "exception", 0, value=""),
    ),
    ("카테고리에 정의하지 않은 키", AMBIGUITY_FILE, _set("categories", "hedge", "note", value="x")),
    ("패턴 정규식 컴파일 실패", AMBIGUITY_FILE, _set("patterns", 0, "regex", value="(좀|약간")),
    (
        "cancel_patterns 정규식 컴파일 실패",
        AMBIGUITY_FILE,
        _set("categories", "vague_quantity", "cancel_patterns", 0, value="[0-9"),
    ),
    ("패턴 category가 계약에 없음", AMBIGUITY_FILE, _set("patterns", 1, "category", value="tone")),
    ("패턴 category가 사전에 없음", AMBIGUITY_FILE, _drop_hedge_category),
]


@pytest.mark.parametrize(
    ("relative", "mutate"),
    [(relative, mutate) for _, relative, mutate in INVALID_CASES],
    ids=[name for name, _, _ in INVALID_CASES],
)
def test_invalid_rubric_raises(rubric_root: Path, relative: Path, mutate: Mutation) -> None:
    _edit(rubric_root, relative, mutate)

    with pytest.raises(RubricLoadError):
        load_rubric(VERSION, root=rubric_root)


def test_empty_level_order_raises(rubric_root: Path) -> None:
    # 레벨 순서와 임계값 표가 둘 다 비면 키 비교는 통과한다
    # → 빈 순서 자체를 형식 오류로 막아야 한다
    _edit(rubric_root, STRUCTURE_FILE, _set("levels", "order", value=[]))
    _edit(rubric_root, LEVELS_FILE, _set("thresholds", "default", value={}))

    with pytest.raises(RubricLoadError):
        load_rubric(VERSION, root=rubric_root)


def test_missing_version_dir_raises(tmp_path: Path) -> None:
    with pytest.raises(RubricLoadError):
        load_rubric("v0.0", root=tmp_path)


def test_missing_ambiguity_file_raises(rubric_root: Path) -> None:
    (rubric_root / VERSION / AMBIGUITY_FILE).unlink()

    with pytest.raises(RubricLoadError):
        load_rubric(VERSION, root=rubric_root)


def test_missing_levels_file_raises(rubric_root: Path) -> None:
    (rubric_root / VERSION / LEVELS_FILE).unlink()

    with pytest.raises(RubricLoadError):
        load_rubric(VERSION, root=rubric_root)


def test_non_utf8_file_raises(rubric_root: Path) -> None:
    # UTF-8이 아닌 파일(예: CP949로 저장)도 RubricLoadError여야 앱이 뜬다 (PR 72 리뷰)
    path = rubric_root / VERSION / AMBIGUITY_FILE
    path.write_bytes(path.read_text(encoding="utf-8").encode("cp949"))

    with pytest.raises(RubricLoadError):
        load_rubric(VERSION, root=rubric_root)


def test_yaml_syntax_error_raises(rubric_root: Path) -> None:
    (rubric_root / VERSION / STRUCTURE_FILE).write_text("elements: [\n", encoding="utf-8")

    with pytest.raises(RubricLoadError):
        load_rubric(VERSION, root=rubric_root)
