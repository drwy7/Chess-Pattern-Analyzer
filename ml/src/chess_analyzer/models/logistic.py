"""Табличная модель M4: логистическая регрессия на чистом Python (без numpy).

Интерпретируемость важнее глубины: коэффициенты и сигмоида. GroupKFold по game_id
делается вызывающим кодом (см. models.evaluation), здесь — только обучение.
"""

from __future__ import annotations

import math
from typing import Sequence


def _sigmoid(z: float) -> float:
    if z >= 0:
        return 1.0 / (1.0 + math.exp(-z))
    ez = math.exp(z)
    return ez / (1.0 + ez)


class LogisticRegression:
    def __init__(self, *, l2: float = 0.01, lr: float = 0.2, epochs: int = 600) -> None:
        self.l2 = l2
        self.lr = lr
        self.epochs = epochs
        self.weights: list[float] = []
        self.bias: float = 0.0
        self.means: list[float] = []
        self.stds: list[float] = []

    def fit(self, X: Sequence[Sequence[float]], y: Sequence[int]) -> "LogisticRegression":
        if not X:
            raise ValueError("Пустая обучающая выборка")
        n = len(X)
        d = len(X[0])
        self.means = [sum(row[j] for row in X) / n for j in range(d)]
        self.stds = [
            (sum((row[j] - self.means[j]) ** 2 for row in X) / n) ** 0.5 or 1.0 for j in range(d)
        ]
        scaled = [[(row[j] - self.means[j]) / self.stds[j] for j in range(d)] for row in X]

        weights = [0.0] * d
        bias = 0.0
        for _ in range(self.epochs):
            grad_w = [0.0] * d
            grad_b = 0.0
            for xi, yi in zip(scaled, y):
                p = _sigmoid(sum(w * x for w, x in zip(weights, xi)) + bias)
                error = p - yi
                grad_b += error
                for j in range(d):
                    grad_w[j] += error * xi[j]
            for j in range(d):
                weights[j] -= self.lr * (grad_w[j] / n + self.l2 * weights[j])
            bias -= self.lr * grad_b / n

        self.weights = weights
        self.bias = bias
        return self

    def predict_proba(self, x: Sequence[float]) -> float:
        if not self.weights:
            raise RuntimeError("Модель не обучена")
        scaled = [(x[j] - self.means[j]) / self.stds[j] for j in range(len(self.weights))]
        return _sigmoid(sum(w * v for w, v in zip(self.weights, scaled)) + self.bias)

    def predict(self, x: Sequence[float], threshold: float = 0.5) -> int:
        return 1 if self.predict_proba(x) >= threshold else 0
