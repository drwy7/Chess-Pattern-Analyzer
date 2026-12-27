"""Чтение/запись датасета M4 в JSONL."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Iterable, Sequence

from .schema import MoveSample


def write_jsonl(path: str | Path, samples: Iterable[MoveSample]) -> int:
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    count = 0
    with target.open("w", encoding="utf-8") as handle:
        for sample in samples:
            handle.write(json.dumps(sample.to_dict(), ensure_ascii=False) + "\n")
            count += 1
    return count


def read_jsonl(path: str | Path) -> list[MoveSample]:
    rows: list[MoveSample] = []
    with Path(path).open("r", encoding="utf-8") as handle:
        for line in handle:
            line = line.strip()
            if line:
                rows.append(MoveSample.from_dict(json.loads(line)))
    return rows


def dataset_stats(samples: Sequence[MoveSample]) -> dict:
    games = {sample.game_id for sample in samples}
    returns = [sample for sample in samples if sample.is_breaking]
    return {
        "rows": len(samples),
        "games": len(games),
        "blunders": sum(1 for sample in samples if sample.is_blunder),
        "breaking": len(returns),
    }
