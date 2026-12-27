"""«Надлом» (breaking point) = non-immediate blunder (формальное определение M4).

Ход игрока, который сам по себе не выглядит зевком — немедленная потеря меньше порога
ошибки (`mistake_cp`), — но после которого оценка с точки зрения игрока устойчиво ниже,
чем до хода, на всём окне наблюдения из `HORIZON` полуходов.

Смысл: обычный blunder виден сразу по cp_loss; «надлом» — это тихий ход, после которого
позиция системно сползает. Раньше здесь была эвристика сдвига средних (окно 8+8 ходов);
она осталась в истории, а текущая формулировка соответствует Passport.md, п. 6.
"""

from __future__ import annotations

from dataclasses import dataclass
from statistics import mean, median

from chess_analyzer.domain.models import BreakingPoint, GameAnalysis, Phase, PlyEval, Side

# Горизонт наблюдения: 4 полухода (2 хода игрока) — «3–4 полухода» из паспорта.
HORIZON = 4
# Немедленная потеря должна быть меньше порога ошибки (mistake_cp=100), иначе это уже зевок.
IMMEDIATE_MAX_CPL = 100
# Минимальная средняя просадка оценки за окно наблюдения (в сантипешках, с точки зрения игрока).
MIN_DECLINE_CP = 80.0


@dataclass(frozen=True)
class BreakingPointSummary:
    games: int
    games_with_breaking_point: int
    median_ply: float | None
    dominant_phase: Phase | None


def _player_score(score_white: int, side: Side) -> float:
    """Оценка с точки зрения игрока (белые: cp, чёрные: −cp)."""
    return float(score_white) if side is Side.WHITE else float(-score_white)


def detect_breaking_point(
    plies: tuple[PlyEval, ...],
    side: Side,
    horizon: int = HORIZON,
    immediate_max: int = IMMEDIATE_MAX_CPL,
    min_decline: float = MIN_DECLINE_CP,
) -> BreakingPoint | None:
    """Ищет non-immediate blunder: тихий ход + устойчивая просадка оценки после него.

    Условия для кандидата (ход игрока `side` в `plies`):
    1. `ply.cp_loss < immediate_max` — немедленной потери нет (это не зевок);
    2. после хода есть `horizon` полуходов окна;
    3. средняя оценка игрока на окне ниже оценки до хода минимум на `min_decline` cp;
    4. на всём окне наблюдения оценка строго ниже, чем до хода (устойчиво).
    Возвращается кандидат с максимальной просадкой.
    """
    if len(plies) < horizon:
        return None

    best_decline = 0.0
    best_anchor: PlyEval | None = None
    best_window: tuple[PlyEval, ...] = ()

    for index, ply in enumerate(plies):
        if ply.side is not side:
            continue
        if ply.cp_loss >= immediate_max:
            continue
        window = plies[index + 1 : index + 1 + horizon]
        if len(window) < horizon:
            break

        pre = _player_score(ply.score_before, side)
        after_values = [_player_score(item.score_after, side) for item in window]
        avg_after = mean(after_values)
        decline = pre - avg_after
        if decline < min_decline:
            continue
        # Устойчивость: ни одна точка окна не должна возвращаться выше старта.
        if any(value >= pre for value in after_values):
            continue
        if decline > best_decline:
            best_decline = decline
            best_anchor = ply
            best_window = window

    if best_anchor is None:
        return None

    return BreakingPoint(
        ply=best_anchor.ply,
        san=best_anchor.san,
        phase=best_anchor.phase,
        window_cp_loss=int(round(best_decline)),
        score_before=best_anchor.score_before,
        score_after=best_window[-1].score_after,
    )


def summarize_breaking_points(analyses: tuple[GameAnalysis, ...]) -> BreakingPointSummary | None:
    """Сводка: как часто и на каком ходу случается надлом (сырая метрика)."""
    points = [analysis.breaking_point for analysis in analyses if analysis.breaking_point]
    if not points:
        return None

    plies = [point.ply for point in points if point]
    phases = [point.phase for point in points if point]
    dominant = max(set(phases), key=phases.count) if phases else None

    return BreakingPointSummary(
        games=len(analyses),
        games_with_breaking_point=len(points),
        median_ply=round(float(median(plies)), 1) if plies else None,
        dominant_phase=dominant,
    )
