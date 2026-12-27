from __future__ import annotations

import pytest

from chess_analyzer.features.stability import curvature_stability


def test_flat_trajectory_has_zero_curvature() -> None:
    evals = [0, 0, 0, 0, 0, 0]
    assert curvature_stability(evals, move_index=1, side="white") == 0.0


def test_monotone_straight_descent_has_zero_curvature() -> None:
    # Ровное сползание: вторая разность = 0.
    evals = [400, 300, 200, 100, 0, -100]
    assert curvature_stability(evals, move_index=1, side="white") == 0.0


def test_sharp_rebound_has_large_curvature() -> None:
    evals = [0, 0, -500, 0, 0]
    sharp = curvature_stability(evals, move_index=1, side="white")
    smooth = curvature_stability([0, -100, -200, -300, -400], move_index=1, side="white")
    assert sharp is not None and smooth is not None
    assert sharp > smooth


def test_perspective_mirrors_for_black() -> None:
    white = curvature_stability([0, 300, 100, 250, 50], move_index=1, side="white")
    black = curvature_stability([0, -300, -100, -250, -50], move_index=1, side="black")
    assert white == black


def test_short_window_returns_none() -> None:
    assert curvature_stability([0, 10], move_index=1, side="white") is None
    assert curvature_stability([], move_index=0, side="white") is None


@pytest.mark.parametrize("side", ["white", "black"])
def test_result_non_negative(side: str) -> None:
    value = curvature_stability([50, -120, 30, 80, -40, 10], move_index=1, side=side)
    assert value is not None and value >= 0
