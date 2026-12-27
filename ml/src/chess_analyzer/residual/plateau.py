"""Калибровка «застоя» (M4, Passport): игрок не выходит из полосы 100 Elo за 50 партий.

Первые ~20 партий — калибровочные, исключаются: рейтинг ещё «ищет» уровень.
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Sequence


@dataclass(frozen=True)
class PlateauResult:
    evaluated: bool
    is_plateau: bool
    games_checked: int
    skipped_calibration: int
    low: int | None
    high: int | None
    span: int | None


def detect_plateau(
    ratings: Sequence[int | None],
    *,
    window: int = 50,
    band: int = 100,
    calibration: int = 20,
) -> PlateauResult:
    known = [int(r) for r in ratings if r is not None]
    if len(known) <= calibration:
        return PlateauResult(False, False, 0, len(known), None, None, None)

    after = known[calibration:]
    tail = after[-window:]
    if len(tail) < window:
        return PlateauResult(False, False, len(tail), calibration, None, None, None)

    low, high = min(tail), max(tail)
    span = high - low
    return PlateauResult(
        evaluated=True,
        is_plateau=span <= band,
        games_checked=len(tail),
        skipped_calibration=calibration,
        low=low,
        high=high,
        span=span,
    )
