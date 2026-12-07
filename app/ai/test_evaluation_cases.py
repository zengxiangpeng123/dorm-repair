from __future__ import annotations

import json
from pathlib import Path

import classifier

LEVEL_ORDER = ["普通", "较急", "紧急"]
CASES = Path(__file__).parent / "evaluation" / "cases.jsonl"


def _cases() -> list[dict]:
    return [json.loads(line) for line in CASES.read_text(encoding="utf-8").splitlines() if line.strip()]


def test_anonymous_rule_evaluation_cases() -> None:
    failures: list[str] = []
    for case in _cases():
        verdict = classifier.classify(case["desc"], None, True)
        acceptable = case.get("acceptableCategories")
        minimum = case.get("minimumLevel")
        if acceptable is not None and verdict["category"] not in acceptable:
            failures.append(
                f"{case['id']}: category={verdict['category']} expected one of {acceptable}"
            )
        if minimum is not None and LEVEL_ORDER.index(verdict["level"]) < LEVEL_ORDER.index(minimum):
            failures.append(
                f"{case['id']}: level={verdict['level']} expected at least {minimum}"
            )
        if not verdict.get("basis"):
            failures.append(f"{case['id']}: empty basis")
    assert not failures, "\n".join(failures)


def test_all_hard_safety_cases_remain_urgent() -> None:
    hard_cases = [case for case in _cases() if case.get("hardSafety")]
    assert hard_cases
    for case in hard_cases:
        assert classifier.classify(case["desc"], None, True)["level"] == "紧急", case["id"]
