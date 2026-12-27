from __future__ import annotations

import pytest

from chess_analyzer.engine.maia import (
    MaiaConfig,
    MaiaUnavailable,
    default_model_dir,
    mmmp_score,
)

STARTING_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"


class DummyPolicy:
    def __init__(self, probability: float | None) -> None:
        self.probability = probability
        self.calls: list[tuple] = []

    def move_probability(self, fen: str, uci: str, elo_self: int, elo_oppo: int) -> float | None:
        self.calls.append((fen, uci, elo_self, elo_oppo))
        return self.probability


def test_mmmp_is_one_minus_move_probability() -> None:
    score = mmmp_score(DummyPolicy(0.2), STARTING_FEN, "e2e4", 1500, 1600)
    assert score == 0.8


def test_mmmp_passes_elo_and_fen_to_policy() -> None:
    policy = DummyPolicy(0.5)
    mmmp_score(policy, STARTING_FEN, "g1f3", 1400, 1650)
    assert policy.calls == [(STARTING_FEN, "g1f3", 1400, 1650)]


def test_mmmp_none_without_policy_or_probability() -> None:
    assert mmmp_score(None, STARTING_FEN, "e2e4") is None
    assert mmmp_score(DummyPolicy(None), STARTING_FEN, "e2e4") is None


def test_mmmp_clamped_to_unit_interval() -> None:
    assert mmmp_score(DummyPolicy(1.2), STARTING_FEN, "e2e4") == 0.0
    assert mmmp_score(DummyPolicy(-0.2), STARTING_FEN, "e2e4") == 1.0


def test_maia_unavailable_is_runtime_error() -> None:
    assert issubclass(MaiaUnavailable, RuntimeError)


def test_default_model_dir_from_env(monkeypatch) -> None:
    monkeypatch.setenv("MAIA_MODEL_DIR", "Z:/models")
    assert default_model_dir() == "Z:/models"
    assert MaiaConfig().game_type in {"rapid", "blitz"}
    with pytest.raises(Exception):
        MaiaConfig(game_type="rapid").game_type = "x"  # frozen dataclass
