"""Residual-подход M4: паттерн — отклонение от типичного поведения рейтинговой полосы."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Iterable, Sequence
from collections import defaultdict
from statistics import mean, pstdev

from chess_analyzer.dataset.schema import MoveSample


@dataclass(frozen=True)
class BucketStat:
    mean: float
    std: float
    n: int


class ResidualBaseline:
    """Ожидаемый cp-loss для рейтинговой корзины и фазы (норма).

    Иерархия фолбэков: (bucket, phase) → bucket → phase → global → None.
    Маленькие выборки (< min_samples) считаются ненадёжными и пропускаются.
    """

    def __init__(self, bucket_size: int = 100, min_samples: int = 30) -> None:
        self.bucket_size = bucket_size
        self.min_samples = min_samples
        self._bucket_phase: dict[tuple[int, str], BucketStat] = {}
        self._bucket: dict[int, BucketStat] = {}
        self._phase: dict[str, BucketStat] = {}
        self._global: BucketStat | None = None

    def _bucket_of(self, rating: int | None) -> int | None:
        if rating is None:
            return None
        return (int(rating) // self.bucket_size) * self.bucket_size

    @staticmethod
    def _stat(values: Sequence[float]) -> BucketStat | None:
        if not values:
            return None
        return BucketStat(mean=mean(values), std=pstdev(values) if len(values) > 1 else 0.0, n=len(values))

    def fit(self, samples: Iterable[MoveSample]) -> "ResidualBaseline":
        bucket_phase: dict[tuple[int, str], list[float]] = defaultdict(list)
        bucket: dict[int, list[float]] = defaultdict(list)
        phase: dict[str, list[float]] = defaultdict(list)
        everything: list[float] = []

        for sample in samples:
            value = float(sample.cp_loss)
            everything.append(value)
            phase[sample.phase].append(value)
            b = self._bucket_of(sample.rating)
            if b is not None:
                bucket[b].append(value)
                bucket_phase[(b, sample.phase)].append(value)

        def keep(groups: dict, min_n: int) -> dict:
            result = {}
            for key, values in groups.items():
                if len(values) >= min_n:
                    stat = self._stat(values)
                    if stat is not None:
                        result[key] = stat
            return result

        self._bucket_phase = keep(bucket_phase, self.min_samples)
        self._bucket = keep(bucket, self.min_samples)
        # Для фаз и глобального — мягче: это общий фолбэк.
        self._phase = {key: stat for key, values in phase.items() if (stat := self._stat(values))}
        self._global = self._stat(everything) if len(everything) >= self.min_samples else None
        return self

    def stat_for(self, rating: int | None, phase: str) -> BucketStat | None:
        b = self._bucket_of(rating)
        if b is not None and (b, phase) in self._bucket_phase:
            return self._bucket_phase[(b, phase)]
        if b is not None and b in self._bucket:
            return self._bucket[b]
        if phase in self._phase:
            return self._phase[phase]
        return self._global

    def expected(self, rating: int | None, phase: str) -> float | None:
        stat = self.stat_for(rating, phase)
        return None if stat is None else round(stat.mean, 2)

    def residual(self, sample: MoveSample) -> float | None:
        """Насколько ход хуже/лучше нормы своей полосы (в cp). >0 — хуже нормы."""
        expected = self.expected(sample.rating, sample.phase)
        if expected is None:
            return None
        return round(sample.cp_loss - expected, 2)

    def zscore(self, sample: MoveSample) -> float | None:
        stat = self.stat_for(sample.rating, sample.phase)
        if stat is None or stat.std <= 0:
            return None
        return round((sample.cp_loss - stat.mean) / stat.std, 3)
