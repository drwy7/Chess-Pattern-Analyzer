"""Обучение и честная оценка M4: GroupKFold по партиям + хронологический holdout."""

from __future__ import annotations

from typing import Callable, Sequence

from chess_analyzer.dataset.io import dataset_stats
from chess_analyzer.dataset.schema import MoveSample
from chess_analyzer.dataset.splits import assert_disjoint, chronological_split, group_kfold
from chess_analyzer.models.logistic import LogisticRegression
from chess_analyzer.models.metrics import BinaryMetrics, binary_metrics

FEATURES: tuple[str, ...] = ("cp_loss", "delta_s")
LABEL = "is_breaking"


def feature_vector(sample: MoveSample, features: Sequence[str] = FEATURES) -> list[float] | None:
    values: list[float] = []
    for name in features:
        value = getattr(sample, name, None)
        if value is None:
            return None
        values.append(float(value))
    return values


def _rows(samples: Sequence[MoveSample], features: Sequence[str], label: str) -> tuple[list[list[float]], list[int]]:
    X: list[list[float]] = []
    y: list[int] = []
    for sample in samples:
        vector = feature_vector(sample, features)
        if vector is None:
            continue
        X.append(vector)
        y.append(1 if getattr(sample, label) else 0)
    return X, y


def _mean(values: Sequence[float | None]) -> float | None:
    known = [value for value in values if value is not None]
    if not known:
        return None
    return round(sum(known) / len(known), 4)


def cross_validate(
    samples: Sequence[MoveSample],
    *,
    features: Sequence[str] = FEATURES,
    label: str = LABEL,
    k: int = 5,
    model_factory: Callable[[], LogisticRegression] = LogisticRegression,
) -> list[dict]:
    folds: list[dict] = []
    for index, (train, test) in enumerate(group_kfold(samples, k=k)):
        assert_disjoint(train, test)
        X_train, y_train = _rows(train, features, label)
        X_test, y_test = _rows(test, features, label)
        if not X_train or not X_test:
            continue
        model = model_factory().fit(X_train, y_train)
        predictions = [model.predict(vector) for vector in X_test]
        metrics: BinaryMetrics = binary_metrics(y_test, predictions)
        folds.append(
            {
                "fold": index,
                "train_rows": len(X_train),
                "test_rows": len(X_test),
                "test_positives": sum(y_test),
                "metrics": metrics.to_dict(),
            }
        )
    return folds


def holdout(
    samples: Sequence[MoveSample],
    *,
    features: Sequence[str] = FEATURES,
    label: str = LABEL,
    test_fraction: float = 0.2,
    model_factory: Callable[[], LogisticRegression] = LogisticRegression,
) -> dict:
    split = chronological_split(samples, test_fraction=test_fraction)
    assert_disjoint(split.train, split.test)
    X_train, y_train = _rows(split.train, features, label)
    X_test, y_test = _rows(split.test, features, label)
    result: dict = {
        "split": split.summary(),
        "train_rows": len(X_train),
        "test_rows": len(X_test),
        "test_positives": sum(y_test),
    }
    if not X_train or not X_test:
        result["metrics"] = None
        return result
    model = model_factory().fit(X_train, y_train)
    predictions = [model.predict(vector) for vector in X_test]
    result["metrics"] = binary_metrics(y_test, predictions).to_dict()
    return result


def evaluate_dataset(
    samples: Sequence[MoveSample],
    *,
    features: Sequence[str] = FEATURES,
    label: str = LABEL,
    k: int = 5,
    test_fraction: float = 0.2,
) -> dict:
    folds = cross_validate(samples, features=features, label=label, k=k)
    hold = holdout(samples, features=features, label=label, test_fraction=test_fraction)
    keys = ("precision", "recall", "f1", "accuracy")
    return {
        "dataset": dataset_stats(samples),
        "label": label,
        "features": list(features),
        "positives": sum(1 for sample in samples if getattr(sample, label)),
        "cv": {
            "folds": folds,
            "mean": {key: _mean([fold["metrics"][key] for fold in folds]) for key in keys},
        },
        "holdout": hold,
    }
