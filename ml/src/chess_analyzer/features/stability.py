"""ΔS — Curvature-Based Stability (ось M4).

Как считаем: берём оценку (cp, с точки зрения игрока) после хода и на горизонте H
полуходов; переводим в пешки; считаем среднюю абсолютную вторую разность
(кривизну) траектории. Большая ΔS — резкие переломы/скачки, маленькая — плавное
сползание. Это операционализация паспорта: ΔS отделяет случайный промах от
системного сползания по форме кривой, а не по величине одной потери.
"""

from __future__ import annotations

from typing import Sequence

HORIZON = 4


def curvature_stability(
    evals_white: Sequence[int],
    move_index: int,
    side: str,
    horizon: int = HORIZON,
) -> float | None:
    """ΔS хода `move_index` (индекс в evals_white: оценка ПОСЛЕ этого полухода).

    evals_white[0] — стартовая позиция, evals_white[k] — после k-го полухода.
    Возвращает None, если в окне меньше трёх точек (недостаточно данных).
    """
    start = move_index
    end = min(start + horizon, len(evals_white) - 1)
    window = evals_white[start : end + 1]
    if len(window) < 3:
        return None

    sign = 1.0 if side == "white" else -1.0
    values = [sign * max(-1000, min(1000, value)) / 100.0 for value in window]
    curvatures = [abs(values[k - 1] - 2.0 * values[k] + values[k + 1]) for k in range(1, len(values) - 1)]
    return round(sum(curvatures) / len(curvatures), 3)
