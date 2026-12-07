from __future__ import annotations

import argparse
import json
from datetime import datetime, timezone
from pathlib import Path

import classifier

LEVEL_ORDER = ["普通", "较急", "紧急"]
DEFAULT_CASES = Path(__file__).parent / "evaluation" / "cases.jsonl"


def load_cases(path: Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def evaluate(cases: list[dict]) -> dict:
    results = []
    category_total = category_correct = level_total = level_correct = 0
    hard_misses = []
    review_count = 0
    for case in cases:
        verdict = classifier.classify(case["desc"], None, True)
        acceptable = case.get("acceptableCategories")
        minimum = case.get("minimumLevel")
        category_ok = acceptable is None or verdict["category"] in acceptable
        level_ok = minimum is None or LEVEL_ORDER.index(verdict["level"]) >= LEVEL_ORDER.index(minimum)
        if acceptable is not None:
            category_total += 1
            category_correct += int(category_ok)
        if minimum is not None:
            level_total += 1
            level_correct += int(level_ok)
        review = verdict.get("fallback", False) or verdict["confidence"] < 0.70 or case.get("hardSafety", False)
        review_count += int(review)
        if case.get("hardSafety") and verdict["level"] != "紧急":
            hard_misses.append(case["id"])
        results.append({
            "id": case["id"],
            "group": case["group"],
            "desc": case["desc"],
            "ruleResult": {
                "category": verdict["category"],
                "level": verdict["level"],
                "confidence": verdict["confidence"],
                "basis": verdict["basis"],
                "source": verdict.get("source", "rule-only"),
                "fallback": verdict.get("fallback", False)
            },
            "expected": {"acceptableCategories": acceptable, "minimumLevel": minimum},
            "modelResult": None,
            "categoryOk": category_ok,
            "levelOk": level_ok,
            "hardSafety": case.get("hardSafety", False),
            "humanReviewRecommended": review
        })
    report = {
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "mode": "rule-baseline-fast",
        "modelComparison": {
            "status": "not_run",
            "reason": "Offline release gate uses the deterministic fast rule baseline. Candidate model comparison requires an approved anonymous endpoint and stays outside the local test."
        },
        "summary": {
            "total": len(cases),
            "categoryAccuracy": round(category_correct / category_total, 4) if category_total else 1.0,
            "levelAccuracy": round(level_correct / level_total, 4) if level_total else 1.0,
            "hardSafetyMisses": hard_misses,
            "humanReviewRecommended": review_count
        },
        "results": results
    }
    return report


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--cases", type=Path, default=DEFAULT_CASES)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    report = evaluate(load_cases(args.cases))
    text = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(text, encoding="utf-8")
    print(json.dumps(report["summary"], ensure_ascii=False, indent=2))
    return 1 if report["summary"]["hardSafetyMisses"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
