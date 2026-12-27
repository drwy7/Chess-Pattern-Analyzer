from __future__ import annotations

from chess_analyzer.domain.models import Phase, PlyEval, Side
from chess_analyzer.patterns.breaking_point import detect_breaking_point


def _ply(index: int, side: Side, before: int, after: int, *, phase: Phase = Phase.MIDDLEGAME) -> PlyEval:
    mover = Side.WHITE if index % 2 == 1 else Side.BLACK
    loss = before - after if mover is Side.WHITE else after - before
    return PlyEval(
        ply=index,
        san=f"m{index}",
        side=mover,
        phase=phase,
        score_before=before,
        score_after=after,
        cp_loss=max(0, loss),
        clock=None,
    )


def test_quiet_move_with_sustained_decline_is_breaking_point() -> None:
    plies = (
        _ply(1, Side.WHITE, 0, 0),
        _ply(2, Side.BLACK, 0, 0),
        _ply(3, Side.WHITE, 0, 0),
        _ply(4, Side.BLACK, 0, 0),
        _ply(5, Side.WHITE, 0, -20),
        _ply(6, Side.BLACK, -20, -90),
        _ply(7, Side.WHITE, -90, -120),
        _ply(8, Side.BLACK, -120, -160),
        _ply(9, Side.WHITE, -160, -200),
        _ply(10, Side.BLACK, -200, -200),
    )
    point = detect_breaking_point(plies, Side.WHITE)
    assert point is not None
    assert point.ply == 5
    assert point.window_cp_loss >= 80


def test_immediate_blunder_is_not_a_non_immediate_blunder() -> None:
    plies = (
        _ply(1, Side.WHITE, 0, 0),
        _ply(2, Side.BLACK, 0, 0),
        _ply(3, Side.WHITE, 0, -300),
        _ply(4, Side.BLACK, -300, -300),
        _ply(5, Side.WHITE, -300, -300),
        _ply(6, Side.BLACK, -300, -300),
        _ply(7, Side.WHITE, -300, -300),
        _ply(8, Side.BLACK, -300, -300),
    )
    assert detect_breaking_point(plies, Side.WHITE) is None


def test_short_game_returns_none() -> None:
    plies = (_ply(1, Side.WHITE, 0, 0), _ply(2, Side.BLACK, 0, 0))
    assert detect_breaking_point(plies, Side.WHITE) is None


def test_rebound_inside_window_breaks_sustainability() -> None:
    # Просадка есть, но в одном из полуходов окно возвращается выше старта.
    plies = (
        _ply(1, Side.WHITE, 0, 0),
        _ply(2, Side.BLACK, 0, 0),
        _ply(3, Side.WHITE, 0, -10),
        _ply(4, Side.BLACK, -10, -100),
        _ply(5, Side.WHITE, -100, 50),
        _ply(6, Side.BLACK, 50, -120),
        _ply(7, Side.WHITE, -120, -120),
    )
    assert detect_breaking_point(plies, Side.WHITE) is None
