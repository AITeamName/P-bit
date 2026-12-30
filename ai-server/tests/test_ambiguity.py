"""모호표현 검출기 테스트 (model-design.md > 6.3, interfaces.md > 3.12 `hits` 규칙).

- 예문 fixture(`tests/fixtures/ambiguity_cases.yaml`) 전체를 실제 v1.0 사전으로 돌린다.
- v1.0 사전으로 만들 수 없는 규칙은 테스트 안에서 만든 작은 사전으로 확인한다.
"""

import time
import unicodedata
from pathlib import Path
from typing import Any

import pytest
import yaml

from src.schemas.ambiguity import AmbiguityRule
from src.services.ambiguity import AmbiguityResult, Hit, detect
from src.services.rubric import Ambiguity, load_rubric

FIXTURE = Path(__file__).parent / "fixtures" / "ambiguity_cases.yaml"
VERSION = "v1.0"


def _load_cases() -> list[dict[str, Any]]:
    data = yaml.safe_load(FIXTURE.read_text(encoding="utf-8"))
    assert data["rubric_version"] == VERSION
    cases: list[dict[str, Any]] = data["cases"]
    return cases


CASES = _load_cases()


@pytest.fixture(scope="module")
def rules() -> Ambiguity:
    return load_rubric(VERSION).ambiguity


def _rules(categories: dict[str, Any], patterns: list[dict[str, str]] | None = None) -> Ambiguity:
    """테스트용 작은 사전. 로더와 같은 모델로 검증·컴파일한다."""
    return Ambiguity.model_validate({"categories": categories, "patterns": patterns or []})


def _spans(result: AmbiguityResult) -> list[tuple[str, int, int, str]]:
    return [(hit.text, hit.start, hit.end, hit.rule.value) for hit in result.hits]


# --- 예문 fixture (v1.0 사전) ---


@pytest.mark.parametrize("case", CASES, ids=[case["name"] for case in CASES])
def test_fixture_case(rules: Ambiguity, case: dict[str, Any]) -> None:
    result = detect(case["text"], rules)

    expected = [(h["text"], h["start"], h["end"], h["rule"]) for h in case["hits"]]
    assert _spans(result) == expected
    assert result.clarity is case["clarity"]


@pytest.mark.parametrize("case", CASES, ids=[case["name"] for case in CASES])
def test_hit_text_matches_source_slice(rules: Ambiguity, case: dict[str, Any]) -> None:
    text = case["text"]
    for hit in detect(text, rules).hits:
        assert text[hit.start : hit.end] == hit.text


def test_positions_are_code_points(rules: Ambiguity) -> None:
    # 이모지는 코드포인트 1개 (interfaces.md 3.8). UTF-16이면 2칸이 된다
    result = detect("😀 알아서 해줘", rules)

    assert result.hits[0] == Hit(text="알아서 해", start=2, end=7, rule=AmbiguityRule.DELEGATION)


def test_matched_rules_are_unique_in_first_seen_order(rules: Ambiguity) -> None:
    result = detect("이거 좋은 말로 적당히 바꿔줘. 그거 괜찮은 걸로", rules)

    assert [hit.rule for hit in result.hits] == [
        AmbiguityRule.VAGUE_REFERENCE,
        AmbiguityRule.VAGUE_QUALITY,
        AmbiguityRule.DELEGATION,
        AmbiguityRule.VAGUE_REFERENCE,
        AmbiguityRule.VAGUE_QUALITY,
    ]
    assert result.matched_rules == (
        AmbiguityRule.VAGUE_REFERENCE,
        AmbiguityRule.VAGUE_QUALITY,
        AmbiguityRule.DELEGATION,
    )


def test_same_input_gives_same_result(rules: Ambiguity) -> None:
    text = "좀 자세히, 알아서 잘 정리해줘. 이거 맞는 것 같아"

    assert detect(text, rules) == detect(text, rules)


def test_no_hit(rules: Ambiguity) -> None:
    result = detect("   ", rules)

    assert result == AmbiguityResult(hits=(), matched_rules=(), clarity=True)


def test_nfd_input_is_not_detected(rules: Ambiguity) -> None:
    # 알려진 누락 — 정규화하지 않는다 (model-design.md 6.3 2단계)
    assert detect(unicodedata.normalize("NFD", "적당히 정리해줘"), rules).hits == ()


def test_pattern_span_keeps_trailing_period(rules: Ambiguity) -> None:
    # 패턴 매칭 구간을 그대로 담는다 (model-design.md 6.3 2단계)
    result = detect("이 구조가 맞는 것 같아.", rules)

    assert _spans(result) == [("것 같아.", 9, 14, "hedge")]


def test_long_digit_input_finishes_quickly(rules: Ambiguity) -> None:
    # 취소 패턴(\d+…)은 숫자가 길게 이어지면 검색 한 번이 무겁다.
    # 후보마다 다시 검색하면 4000자에서 수십 초가 걸리므로,
    # 카테고리별로 한 번만 검사해야 한다 (PR 72 리뷰)
    text = "짧게" * 1000 + "1" * 2000  # 4000자, 단위가 없어 취소되지 않는다

    start = time.perf_counter()
    result = detect(text, rules)
    elapsed = time.perf_counter() - start

    assert len(result.hits) == 1000
    assert elapsed < 2.0


# --- 작은 사전으로 확인하는 규칙 ---


def test_term_wins_over_pattern_on_same_span() -> None:
    # 같은 시작·같은 길이면 사전 term이 패턴보다 우선 (3.12 겹침)
    rules = _rules(
        {
            "hedge": {"weight": "mid", "terms": ["알아서"]},
            "delegation": {"weight": "high", "terms": ["x"]},
        },
        [{"regex": "알아서", "category": "delegation"}],
    )

    assert _spans(detect("알아서 해", rules)) == [("알아서", 0, 3, "hedge")]


def test_candidate_partly_overlapping_exception_is_dropped() -> None:
    # 예외 구간과 한 글자라도 겹치면 카테고리와 관계없이 버린다 (6.3 3단계)
    rules = _rules(
        {
            "vague_quantity": {
                "weight": "high",
                "terms": ["간단하게"],
                "exception": ["핵심만 간단"],
            },
            "vague_quality": {"weight": "mid", "terms": ["간단"]},
        }
    )

    assert detect("핵심만 간단하게 정리", rules).hits == ()


def test_overlapping_exception_phrases_are_merged() -> None:
    # 예외 문구끼리 겹치면 합친 범위가 예외 구간이다 (6.3 1단계)
    rules = _rules(
        {
            "vague_quantity": {
                "weight": "high",
                "terms": ["짧게"],
                "exception": ["핵심만", "만 간단"],
            },
            "vague_quality": {"weight": "mid", "terms": ["간단히"]},
        }
    )

    # "핵심만"(0~3) ∪ "만 간단"(2~6) = 0~6 → "간단히"(4~7) 버림, "짧게"는 남음
    assert _spans(detect("핵심만 간단히 짧게", rules)) == [("짧게", 8, 10, "vague_quantity")]


def test_overlap_chain_keeps_separated_candidates() -> None:
    # A(0~4)와 B(3~6), B와 C(4~6)가 겹치고 A와 C는 안 겹친다 → A, C (6.3 4단계)
    rules = _rules({"vague_reference": {"weight": "low", "terms": ["가나다라", "라마바", "마바"]}})

    assert _spans(detect("가나다라마바", rules)) == [
        ("가나다라", 0, 4, "vague_reference"),
        ("마바", 4, 6, "vague_reference"),
    ]


def test_zero_length_match_is_ignored() -> None:
    rules = _rules(
        {"hedge": {"weight": "mid", "terms": ["x"]}},
        [{"regex": "(?=간)", "category": "hedge"}],
    )

    assert detect("간단히", rules).hits == ()


def test_repeated_term_is_found_without_overlap() -> None:
    rules = _rules({"vague_reference": {"weight": "low", "terms": ["이거"]}})

    assert _spans(detect("이거이거", rules)) == [
        ("이거", 0, 2, "vague_reference"),
        ("이거", 2, 4, "vague_reference"),
    ]


def test_cancel_pattern_drops_only_its_category() -> None:
    rules = _rules(
        {
            "vague_quantity": {"weight": "high", "terms": ["짧게"], "cancel_patterns": [r"\d+줄"]},
            "delegation": {"weight": "high", "terms": ["알아서"]},
        }
    )

    assert _spans(detect("알아서 짧게\n3줄로", rules)) == [("알아서", 0, 3, "delegation")]


@pytest.mark.parametrize(
    ("text", "clarity"),
    [
        ("가", False),  # high 1건
        ("나", True),  # mid 1건
        ("나 나", False),  # mid 2건 (같은 표현도 각각)
        ("다 다 다", True),  # low만
    ],
)
def test_clarity_by_weight(text: str, clarity: bool) -> None:
    rules = _rules(
        {
            "delegation": {"weight": "high", "terms": ["가"]},
            "hedge": {"weight": "mid", "terms": ["나"]},
            "vague_reference": {"weight": "low", "terms": ["다"]},
        }
    )

    assert detect(text, rules).clarity is clarity
