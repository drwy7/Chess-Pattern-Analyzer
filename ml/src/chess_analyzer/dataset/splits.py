"""Сплиты датасета M4: только по партиям, по времени — без утечки будущего."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Sequence

from .schema import MoveSample


@dataclass(frozen=True)
class Split:
    train: list[MoveSample]
    test: list[MoveSample]
    train_games: tuple[str, ...]
    test_games: tuple[str, ...]

    def summary(self) -> dict:
        return {
            "train_games": len(self.train_games),
            "test_games": len(self.test_games),
            "train_rows": len(self.train),
            "test_rows": len(self.test),
        }


def _ordered_games(samples: Sequence[MoveSample]) -> list[str]:
    """Партии в хронологическом порядке: дата, затем game_id (для детерминизма)."""
    dates: dict[str, str] = {}
    for sample in samples:
        dates[sample.game_id] = max(dates.get(sample.game_id, ""), sample.game_date or "")
    return sorted(dates, key=lambda game_id: (dates[game_id], game_id))


def chronological_split(samples: Sequence[MoveSample], test_fraction: float = 0.2) -> Split:
    """Старые партии → train, новые → test. Партии не пересекаются."""
    games = _ordered_games(samples)
    if not games:
        return Split([], [], (), ())
    if len(games) == 1:
        return Split(list(samples), [], tuple(games), ())

    n_test = max(1, round(len(games) * test_fraction))
    n_test = min(n_test, len(games) - 1)
    train_games = set(games[: len(games) - n_test])
    test_games = set(games[len(games) - n_test :])

    return Split(
        train=[sample for sample in samples if sample.game_id in train_games],
        test=[sample for sample in samples if sample.game_id in test_games],
        train_games=tuple(g for g in games if g in train_games),
        test_games=tuple(g for g in games if g in test_games),
    )


def group_kfold(samples: Sequence[MoveSample], k: int = 5) -> list[tuple[list[MoveSample], list[MoveSample]]]:
    """K фолдов строго по game_id (одна партия целиком в одном фолде)."""
    games = _ordered_games(samples)
    if k < 2:
        raise ValueError("k должно быть >= 2")
    k = min(k, len(games)) if games else k
    folds: list[list[str]] = [[] for _ in range(k)]
    for index, game_id in enumerate(games):
        folds[index % k].append(game_id)

    result: list[tuple[list[MoveSample], list[MoveSample]]] = []
    for fold in folds:
        test_games = set(fold)
        result.append(
            (
                [sample for sample in samples if sample.game_id not in test_games],
                [sample for sample in samples if sample.game_id in test_games],
            )
        )
    return result


def assert_disjoint(train: Sequence[MoveSample], test: Sequence[MoveSample]) -> None:
    """Страховка от утечки: ни одна партия не может быть в обоих сплитах."""
    overlap = {sample.game_id for sample in train} & {sample.game_id for sample in test}
    if overlap:
        raise ValueError(f"Утечка: партии в train и test одновременно: {sorted(overlap)[:3]}")
