from __future__ import annotations

from chess_analyzer.dataset.schema import MoveSample
from chess_analyzer.models.evaluation import cross_validate, evaluate_dataset, holdout
from chess_analyzer.models.logistic import LogisticRegression
from chess_analyzer.models.metrics import binary_metrics


def make_sample(game_id: str, i: int, *, breaking: bool, cpl: int) -> MoveSample:
    return MoveSample(
        game_id=game_id,
        player="Alice",
        game_date=f"2026-03-{int(game_id.lstrip('g')) + 1:02d}",
        rating=1200,
        ply=i + 1,
        move_number=i // 2 + 1,
        phase="middlegame",
        side="white",
        cp_loss=cpl,
        severity=None,
        score_before=0,
        score_after=0,
        delta_s=float(i),
        mmmp=None,
        is_blunder=cpl >= 200,
        is_breaking=breaking,
    )


def synthetic() -> list[MoveSample]:
    # 20 партий × 6 строк; «надлом» идеально отделяется по cpl (учебный пример).
    rows: list[MoveSample] = []
    for game in range(20):
        for i in range(6):
            breaking = i == 2
            rows.append(make_sample(f"g{game}", i, breaking=breaking, cpl=300 if breaking else 10))
    return rows


def test_logistic_learns_separable_data() -> None:
    model = LogisticRegression(lr=0.5, epochs=400).fit([[0.0], [1.0], [2.0], [3.0]], [0, 0, 1, 1])
    assert model.predict([3.0]) == 1
    assert model.predict([0.0]) == 0
    assert 0.5 < model.predict_proba([2.5]) <= 1.0


def test_binary_metrics() -> None:
    metrics = binary_metrics([1, 1, 0, 0], [1, 0, 1, 0])
    assert (metrics.tp, metrics.fp, metrics.fn, metrics.tn) == (1, 1, 1, 1)
    assert metrics.precision == 0.5 and metrics.recall == 0.5
    assert metrics.f1 == 0.5 and metrics.accuracy == 0.5
    empty = binary_metrics([0, 0], [0, 0])
    assert empty.precision is None  # нет положительных предсказаний — не врём «1.0»


def test_cross_validation_grouped_by_game_and_separable() -> None:
    rows = synthetic()
    folds = cross_validate(rows, k=5)
    assert len(folds) == 5
    for fold in folds:
        assert fold["test_rows"] == 24  # 4 партии × 6 ходов
        assert fold["metrics"]["recall"] == 1.0
        assert fold["metrics"]["precision"] == 1.0


def test_holdout_is_chronological_and_disjoint() -> None:
    result = holdout(synthetic(), test_fraction=0.2)
    assert result["split"]["train_games"] == 16 and result["split"]["test_games"] == 4
    assert result["metrics"]["recall"] == 1.0


def test_evaluate_dataset_structure() -> None:
    report = evaluate_dataset(synthetic(), k=4)
    assert report["dataset"]["games"] == 20
    assert report["positives"] == 20
    assert report["cv"]["mean"]["recall"] == 1.0
    assert report["holdout"]["metrics"]["precision"] == 1.0
