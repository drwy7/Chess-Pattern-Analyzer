from __future__ import annotations

from chess_analyzer.dataset.schema import MoveSample
from chess_analyzer.residual.baseline import ResidualBaseline
from chess_analyzer.residual.plateau import detect_plateau


def sample(*, rating: int | None = 1200, phase: str = "opening", cpl: int = 20, game_id: str = "g") -> MoveSample:
    return MoveSample(
        game_id=game_id,
        player="Alice",
        game_date="2026-01-01",
        rating=rating,
        ply=1,
        move_number=1,
        phase=phase,
        side="white",
        cp_loss=cpl,
        severity=None,
        score_before=0,
        score_after=-cpl,
        delta_s=0.0,
        mmmp=None,
        is_blunder=False,
        is_breaking=False,
    )


def test_residual_baseline_by_rating_bucket_and_phase() -> None:
    rows = [sample(rating=1200, phase="opening", cpl=20 + (i % 5)) for i in range(40)]
    rows += [sample(rating=1400, phase="opening", cpl=60 + (i % 5)) for i in range(40)]
    baseline = ResidualBaseline(bucket_size=100, min_samples=30).fit(rows)

    assert baseline.expected(1200, "opening") == 22.0
    assert baseline.expected(1400, "opening") == 62.0
    assert baseline.residual(sample(cpl=52)) == 30.0
    assert baseline.zscore(sample(cpl=52)) is not None


def test_small_bucket_falls_back_to_phase() -> None:
    rows = [sample(rating=1200, cpl=20) for _ in range(10)]  # меньше min_samples
    baseline = ResidualBaseline(min_samples=30).fit(rows)
    # Корзина отброшена, сработал фолбэк по фазе.
    assert baseline.expected(1250, "opening") == 20.0
    assert baseline.expected(1250, "unknown-phase") is None


def test_unknown_rating_uses_phase_fallback() -> None:
    rows = [sample(rating=None, phase="endgame", cpl=30) for _ in range(40)]
    baseline = ResidualBaseline(min_samples=30).fit(rows)
    assert baseline.expected(None, "endgame") == 30.0


def test_plateau_requires_enough_games_after_calibration() -> None:
    result = detect_plateau([1200] * 30)
    assert result.evaluated is False
    assert result.is_plateau is False


def test_plateau_detected_inside_band() -> None:
    ratings = [1000] * 20 + [1200, 1250] * 25
    result = detect_plateau(ratings)
    assert result.evaluated and result.is_plateau
    assert result.span == 50 and result.skipped_calibration == 20
    assert result.games_checked == 50


def test_plateau_not_detected_when_rating_breaks_band() -> None:
    ratings = [1000] * 20 + [1200] * 25 + [1400] * 25
    result = detect_plateau(ratings)
    assert result.evaluated and not result.is_plateau
    assert result.span == 200
