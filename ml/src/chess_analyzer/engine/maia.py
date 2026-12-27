"""MMMP (Maia) — «человеческая» ось M4 на настоящей Maia-2.

MMMP = 1 − P_maia(сыгранный ход | позиция, рейтинг игрока и соперника).
Чем ближе к 1, тем нетипичнее ход для игрока его рейтинга.

Модель — предобученная Maia-2 (CSSLab, MIT): `pip install maia2` + CPU-torch.
Веса (~rapid/blitz .pt) скачиваются в `MAIA_MODEL_DIR` при первом вызове
`load_maia`. Пакет/веса опциональны: без них `load_maia` бросает
`MaiaUnavailable`, а датасет и модель работают без MMMP (mmmp = None).
"""

from __future__ import annotations

import os
from dataclasses import dataclass
from typing import Protocol, runtime_checkable

import chess


@dataclass(frozen=True)
class MaiaConfig:
    game_type: str = "rapid"  # "rapid" | "blitz"
    model_dir: str = "maia2_models"
    device: str = "cpu"
    default_elo: int = 1500


class MaiaUnavailable(RuntimeError):
    """Maia-2 недоступна (нет пакета, весов или рантайма)."""


@runtime_checkable
class HumanMovePolicy(Protocol):
    def move_probability(self, fen: str, uci: str, elo_self: int, elo_oppo: int) -> float | None:
        """Вероятность хода для игрока рейтинга elo_self против elo_oppo, 0..1."""


def mmmp_score(
    policy: HumanMovePolicy | None,
    fen: str,
    uci: str,
    elo_self: int = 1500,
    elo_oppo: int = 1500,
) -> float | None:
    """MMMP = 1 − P(ход). None, если политики нет или вероятность не получена."""
    if policy is None:
        return None
    probability = policy.move_probability(fen, uci, int(elo_self), int(elo_oppo))
    if probability is None:
        return None
    return round(max(0.0, min(1.0, 1.0 - float(probability))), 4)


class MaiaPolicy:
    """Обёртка над maia2.inference.inference_each: одна позиция → вероятности ходов."""

    def __init__(self, model: object, prepared: list, game_type: str = "rapid") -> None:
        self._model = model
        self._prepared = prepared
        self.game_type = game_type
        self._inference = None

    def _infer(self):
        if self._inference is None:
            from maia2 import inference  # локальный импорт: без maia2 пакет не обязателен

            self._inference = inference
        return self._inference

    def move_probability(self, fen: str, uci: str, elo_self: int, elo_oppo: int) -> float | None:
        inference = self._infer()
        try:
            move_probs, _win_prob = inference.inference_each(
                self._model, self._prepared, fen, int(elo_self), int(elo_oppo)
            )
        except (ValueError, IndexError):
            # Терминальная позиция/невалидный FEN — MMMP не определён, не роняем пайплайн.
            return None
        value = move_probs.get(uci)
        return float(value) if value is not None else 0.0


def load_maia(config: MaiaConfig | None = None) -> HumanMovePolicy:
    """Загружает предобученную Maia-2 (rapid/blitz). Первый вызов может скачать веса."""
    config = config or MaiaConfig()
    try:
        from maia2 import inference, model
    except Exception as exc:  # ImportError + несовместимости torch
        raise MaiaUnavailable(
            "Maia-2 недоступна: пакет maia2/torch не установлен "
            "(pip install maia2 torch). Ось MMMP остаётся None."
        ) from exc

    try:
        maia_model = model.from_pretrained(
            type=config.game_type, device=config.device, save_root=config.model_dir
        )
    except Exception as exc:
        raise MaiaUnavailable(f"Maia-2 недоступна: не удалось загрузить веса ({exc})") from exc

    return MaiaPolicy(maia_model, inference.prepare(), game_type=config.game_type)


def default_model_dir() -> str:
    return os.environ.get("MAIA_MODEL_DIR", "maia2_models")
