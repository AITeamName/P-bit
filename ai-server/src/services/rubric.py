"""루브릭 로더: 버전 디렉터리의 루브릭 파일을 읽고 형식을 검증한다.

- 루브릭 파일 구조: `docs/dev/llm/model-design.md` > 4.1
- 요소 정의·레벨 임계값·화면 속성 대응표: 같은 문서 4.3 · 1.5 · 4.6
- 모호표현 사전·패턴 규칙: 같은 문서 6.1 · 6.2.
  정규식은 읽을 때 `re.MULTILINE`으로 컴파일한다 (6.3).
- 읽는 파일은 `structure.yaml`, `ko/levels.yaml`, `ko/ambiguity.yaml` 세 개뿐이다.
  버전 디렉터리의 다른 파일은 무시한다.
- 버전은 인자로 받는다. `RUBRIC_VERSION` 환경변수는 여기서 읽지 않는다.
- 어떤 이유로 실패하든 `RubricLoadError` 하나로 던진다.
"""

import re
from itertools import pairwise
from pathlib import Path
from typing import Annotated, Any, Literal, Self

import yaml
from pydantic import (
    BaseModel,
    BeforeValidator,
    ConfigDict,
    Field,
    ValidationError,
    model_validator,
)

from src.schemas.ambiguity import AmbiguityRule

# src/services/rubric.py 기준으로 ai-server/prompts/rubric
RUBRIC_ROOT = Path(__file__).resolve().parents[2] / "prompts" / "rubric"

STRUCTURE_FILE = Path("structure.yaml")
LEVELS_FILE = Path("ko") / "levels.yaml"
AMBIGUITY_FILE = Path("ko") / "ambiguity.yaml"


class RubricLoadError(Exception):
    """루브릭을 읽지 못했거나 형식이 잘못됐다. 메시지에 버전·파일·이유를 담는다."""


class _RubricModel(BaseModel):
    # 읽은 뒤 바꿀 수 없게 하고, 정의하지 않은 키(오타 등)는 거부한다
    model_config = ConfigDict(frozen=True, extra="forbid")


class Element(_RubricModel):
    key: str
    question: str
    judge: Literal["llm", "code"]


class LevelStructure(_RubricModel):
    order: tuple[str, ...] = Field(min_length=1)  # 낮은 레벨부터. 빈 목록은 형식 오류
    gate_basis: str


class Structure(_RubricModel):
    """`structure.yaml` (언어 무관)."""

    rubric_version: str
    element_set_size: int
    elements: tuple[Element, ...]
    probe_priority: tuple[str, ...]
    levels: LevelStructure
    attribute_map: dict[str, str | None]  # None = 보조 속성 (레벨 계산 밖)
    aux_labels: tuple[str, ...]

    @model_validator(mode="after")
    def _check_consistency(self) -> Self:
        keys = [element.key for element in self.elements]
        if len(keys) != self.element_set_size:
            raise ValueError(
                f"element_set_size({self.element_set_size})와 요소 수({len(keys)})가 다르다"
            )
        if len(set(keys)) != len(keys):
            raise ValueError(f"요소 key가 중복된다: {keys}")

        # 되묻기 순서는 LLM 판정 요소를 빠짐없이 한 번씩 담는다 (순서는 자유)
        llm_keys = {element.key for element in self.elements if element.judge == "llm"}
        if len(set(self.probe_priority)) != len(self.probe_priority):
            raise ValueError(f"probe_priority에 중복이 있다: {list(self.probe_priority)}")
        if set(self.probe_priority) != llm_keys:
            raise ValueError(
                f"probe_priority는 judge가 llm인 요소 {sorted(llm_keys)}와 같아야 한다: "
                f"{list(self.probe_priority)}"
            )

        for attribute, target in self.attribute_map.items():
            if target is not None and target not in keys:
                raise ValueError(
                    f"attribute_map.{attribute}의 대상 {target!r}은 요소 key도 null도 아니다"
                )
        return self


class Thresholds(_RubricModel):
    # v1.0은 도메인 구분 없이 default 하나 (model-design.md > 1.5)
    default: dict[str, int]  # 레벨 → 되묻기 전 충족 요소 수 하한


class Levels(_RubricModel):
    """`ko/levels.yaml` (언어 종속)."""

    thresholds: Thresholds


def _compile_regex(value: Any) -> Any:
    """정규식 문자열을 `re.MULTILINE`만 켜고 컴파일한다 (model-design.md > 6.3)."""
    if not isinstance(value, str):
        return value  # 문자열이 아니면 아래 타입 검증에서 걸린다
    try:
        return re.compile(value, re.MULTILINE)
    except re.error as error:
        # pydantic은 ValueError만 검증 오류로 모은다
        raise ValueError(f"정규식을 컴파일할 수 없다: {error}") from error


# 읽을 때 컴파일해 두고 검출할 때마다 다시 컴파일하지 않는다
CompiledRegex = Annotated[re.Pattern[str], BeforeValidator(_compile_regex)]
NonEmptyText = Annotated[str, Field(min_length=1)]  # 빈 문자열은 모든 위치에 맞는다


class AmbiguityCategory(_RubricModel):
    weight: Literal["high", "mid", "low"]
    terms: tuple[NonEmptyText, ...] = Field(min_length=1)
    exception: tuple[NonEmptyText, ...] = ()
    cancel_patterns: tuple[CompiledRegex, ...] = ()


class AmbiguityPattern(_RubricModel):
    regex: CompiledRegex
    category: AmbiguityRule


class Ambiguity(_RubricModel):
    """`ko/ambiguity.yaml` (언어 종속)."""

    # 키는 응답 hits[].rule 값이라 계약의 5개 안에서만 허용한다 (interfaces.md > 3.12)
    categories: dict[AmbiguityRule, AmbiguityCategory]
    patterns: tuple[AmbiguityPattern, ...] = ()

    @model_validator(mode="after")
    def _check_pattern_categories(self) -> Self:
        missing = [p.category.value for p in self.patterns if p.category not in self.categories]
        if missing:
            raise ValueError(f"patterns의 category가 categories에 없다: {missing}")
        return self


class Rubric(_RubricModel):
    structure: Structure
    levels: Levels
    ambiguity: Ambiguity

    @property
    def element_keys(self) -> tuple[str, ...]:
        """요소 key를 `structure.yaml` 정의 순서대로 돌려준다."""
        return tuple(element.key for element in self.structure.elements)

    @model_validator(mode="after")
    def _check_thresholds(self) -> Self:
        order = self.structure.levels.order
        table = self.levels.thresholds.default
        if set(table) != set(order):
            raise ValueError(
                f"thresholds.default의 레벨 {sorted(table)}이 levels.order {list(order)}와 다르다"
            )

        values = [table[level] for level in order]
        if any(low >= high for low, high in pairwise(values)):
            raise ValueError(f"임계값이 levels.order 순서로 커지지 않는다: {values}")
        if values[0] != 0:
            raise ValueError(f"최하위 레벨 {order[0]}의 임계값은 0이어야 한다: {values[0]}")
        if values[-1] > self.structure.element_set_size:
            raise ValueError(
                f"최상위 레벨 {order[-1]}의 임계값 {values[-1]}이 "
                f"element_set_size({self.structure.element_set_size})보다 크다"
            )
        return self


def load_rubric(version: str, root: Path = RUBRIC_ROOT) -> Rubric:
    """`root/version/`의 루브릭을 읽어 검증한 뒤 돌려준다. 실패하면 `RubricLoadError`."""
    version_dir = root / version
    if not version_dir.is_dir():
        raise RubricLoadError(f"[{version}] 루브릭 버전 디렉터리가 없다: {version_dir}")

    raw = {
        "structure": _read_yaml(version_dir, STRUCTURE_FILE, version),
        "levels": _read_yaml(version_dir, LEVELS_FILE, version),
        "ambiguity": _read_yaml(version_dir, AMBIGUITY_FILE, version),
    }
    try:
        rubric = Rubric.model_validate(raw)
    except ValidationError as error:
        # 오류 위치(loc)의 첫 칸이 structure / levels / ambiguity라 어느 파일인지 드러난다
        raise RubricLoadError(f"[{version}] 루브릭 형식 오류\n{error}") from error

    if rubric.structure.rubric_version != version:
        raise RubricLoadError(
            f"[{version}] {STRUCTURE_FILE}의 rubric_version "
            f"{rubric.structure.rubric_version!r}이 디렉터리 이름과 다르다"
        )
    return rubric


def _read_yaml(version_dir: Path, relative: Path, version: str) -> dict[str, Any]:
    path = version_dir / relative
    try:
        with path.open(encoding="utf-8") as file:
            data = yaml.safe_load(file)
    except OSError as error:
        raise RubricLoadError(f"[{version}] {relative}을 읽을 수 없다: {error}") from error
    except UnicodeDecodeError as error:
        # ValueError 계열이라 위 두 처리에 걸리지 않는다
        raise RubricLoadError(f"[{version}] {relative}이 UTF-8이 아니다: {error}") from error
    except yaml.YAMLError as error:
        raise RubricLoadError(f"[{version}] {relative}의 YAML 문법 오류: {error}") from error

    if not isinstance(data, dict):
        raise RubricLoadError(f"[{version}] {relative}의 최상위가 매핑(key: value)이 아니다")
    return data
