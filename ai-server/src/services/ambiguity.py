"""모호표현 검출기 (model-design.md > 6.3, interfaces.md > 3.12 `hits` 규칙).

- LLM을 부르지 않는 순수 함수다. 같은 입력과 사전이면 항상 같은 결과를 낸다.
- 사전·패턴은 루브릭(`ko/ambiguity.yaml`)에서만 받는다. 코드에 표현을 두지 않는다.
- 입력을 정규화하지 않는다. `start`/`end`는 원문의 코드포인트 위치다 (interfaces.md > 3.8).
- `/v1/ambiguity/check`와 `/v1/analyze`의 `clarity`가 같은 함수를 쓴다.
"""

import re
from dataclasses import dataclass

from src.schemas.ambiguity import AmbiguityRule
from src.services.rubric import Ambiguity


@dataclass(frozen=True)
class Hit:
    text: str
    start: int
    end: int  # 포함하지 않는다
    rule: AmbiguityRule


@dataclass(frozen=True)
class AmbiguityResult:
    hits: tuple[Hit, ...]  # start 오름차순
    matched_rules: tuple[AmbiguityRule, ...]  # hits에 처음 나온 순서, 중복 없음
    clarity: bool


@dataclass(frozen=True)
class _Candidate:
    start: int
    end: int
    rule: AmbiguityRule
    is_term: bool  # 같은 시작·같은 길이면 사전 term을 패턴보다 우선한다

    def overlaps(self, start: int, end: int) -> bool:
        return self.start < end and start < self.end


def detect(text: str, rules: Ambiguity) -> AmbiguityResult:
    exceptions = _exception_spans(text, rules)
    found = _find_candidates(text, rules)
    # 3단계: 숫자·단위 분량 표현이 원문 어디에든 있으면 그 카테고리 후보를 모두 버린다.
    # 취소 검사는 원문 전체 검색이라, 후보마다가 아니라 후보가 있는 카테고리마다 한 번만 한다
    cancelled = {rule for rule in {c.rule for c in found} if _is_cancelled(text, rules, rule)}
    candidates = [
        candidate
        for candidate in found
        # 3단계: 예외 구간과 한 글자라도 겹치면 카테고리와 관계없이 버린다
        if not any(candidate.overlaps(start, end) for start, end in exceptions)
        and candidate.rule not in cancelled
    ]
    chosen = _resolve_overlaps(candidates)

    hits = tuple(Hit(text[c.start : c.end], c.start, c.end, c.rule) for c in chosen)
    matched_rules = tuple(dict.fromkeys(hit.rule for hit in hits))
    return AmbiguityResult(hits=hits, matched_rules=matched_rules, clarity=_clarity(hits, rules))


def _exception_spans(text: str, rules: Ambiguity) -> list[tuple[int, int]]:
    """1단계: 모든 카테고리의 예외 문구가 나오는 위치마다 구간을 만들고, 겹치면 합친다."""
    spans: list[tuple[int, int]] = []
    for category in rules.categories.values():
        for phrase in category.exception:
            # 예외는 나오는 위치마다 구간이 되므로 겹치는 위치도 모두 찾는다
            start = text.find(phrase)
            while start != -1:
                spans.append((start, start + len(phrase)))
                start = text.find(phrase, start + 1)

    merged: list[tuple[int, int]] = []
    for start, end in sorted(spans):
        if merged and start < merged[-1][1]:
            merged[-1] = (merged[-1][0], max(merged[-1][1], end))
        else:
            merged.append((start, end))
    return merged


def _find_candidates(text: str, rules: Ambiguity) -> list[_Candidate]:
    """2단계: 사전 term(부분 문자열)과 패턴(정규식)의 검출 후보."""
    candidates: list[_Candidate] = []
    for rule, category in rules.categories.items():
        for term in category.terms:
            # 같은 term이 이어서 나오면 앞에서부터 겹치지 않게 찾는다
            for match in re.finditer(re.escape(term), text):
                candidates.append(_Candidate(match.start(), match.end(), rule, is_term=True))
    for pattern in rules.patterns:
        for match in pattern.regex.finditer(text):
            if match.end() > match.start():  # 길이 0 매칭은 후보로 삼지 않는다
                candidates.append(
                    _Candidate(match.start(), match.end(), pattern.category, is_term=False)
                )
    return candidates


def _is_cancelled(text: str, rules: Ambiguity, rule: AmbiguityRule) -> bool:
    return any(regex.search(text) for regex in rules.categories[rule].cancel_patterns)


def _resolve_overlaps(candidates: list[_Candidate]) -> list[_Candidate]:
    """4단계: 우선순위(긴 것 → 먼저 시작 → term)가 높은 후보부터, 고른 것과 안 겹치면 남긴다."""
    ordered = sorted(candidates, key=lambda c: (-(c.end - c.start), c.start, not c.is_term))
    chosen: list[_Candidate] = []
    for candidate in ordered:
        if not any(candidate.overlaps(kept.start, kept.end) for kept in chosen):
            chosen.append(candidate)
    return sorted(chosen, key=lambda c: c.start)


def _clarity(hits: tuple[Hit, ...], rules: Ambiguity) -> bool:
    """5단계: high 1건 이상 또는 mid 2건 이상이면 false. low만 있거나 검출이 없으면 true."""
    weights = [rules.categories[hit.rule].weight for hit in hits]
    return weights.count("high") == 0 and weights.count("mid") < 2
