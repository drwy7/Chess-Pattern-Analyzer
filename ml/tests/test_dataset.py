from __future__ import annotations

import chess

from chess_analyzer.dataset.build import samples_from_payload
from chess_analyzer.dataset.io import dataset_stats, read_jsonl, write_jsonl
from chess_analyzer.dataset.schema import MoveSample
from chess_analyzer.dataset.splits import assert_disjoint, chronological_split, group_kfold

RUY_MOVES = [
    "e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Ba4", "Nf6", "O-O", "Be7", "Re1", "b5", "Bb3", "d6",
]
# Тихий ход Bb5 (ply 5) с немедленной потерей 20 cp, после которого оценка устойчиво падает.
RUY_EVALS = [0, 0, 0, 0, 0, -20, -90, -120, -160, -200, -200, -200, -200, -200, -200]


def make_payload(evals=RUY_EVALS, *, side="white", game_id="g1", date_rating=1200) -> dict:
    board = chess.Board()
    fens = [board.fen()]
    for san in RUY_MOVES:
        board.push_san(san)
        fens.append(board.fen())
    return {
        "game_id": game_id,
        "white": "Alice",
        "black": "Bob",
        "white_elo": date_rating,
        "black_elo": date_rating,
        "player_side": side,
        "moves": list(RUY_MOVES),
        "fens": fens,
        "evals": list(evals),
        "errors": [],
    }


def make_sample(game_id: str, date: str, *, cpl: int = 0, breaking: bool = False) -> MoveSample:
    return MoveSample(
        game_id=game_id,
        player="Alice",
        game_date=date,
        rating=1200,
        ply=1,
        move_number=1,
        phase="opening",
        side="white",
        cp_loss=cpl,
        severity=None,
        score_before=0,
        score_after=0,
        delta_s=0.0,
        mmmp=None,
        is_blunder=False,
        is_breaking=breaking,
    )


def test_samples_from_payload_marks_only_player_moves() -> None:
    rows = samples_from_payload(make_payload())
    assert len(rows) == 7  # белые сделали 7 ходов в 14 полуходах
    assert {row.side for row in rows} == {"white"}
    assert rows[0].ply == 1
    assert rows[0].rating == 1200 and rows[0].game_date is None
    assert rows[0].delta_s is not None
    assert rows[0].mmmp is None


def test_breaking_point_is_labeled_from_formal_detector() -> None:
    rows = samples_from_payload(make_payload())
    breaking = [row for row in rows if row.is_breaking]
    assert [row.ply for row in breaking] == [5]  # Bb5 — тихий ход перед сползанием


class DummyMaia:
    def __call__(self, fen: str, uci: str, elo_self: int, elo_oppo: int) -> float | None:
        return 0.25

    def move_probability(self, fen: str, uci: str, elo_self: int, elo_oppo: int) -> float | None:
        return 0.25


def test_samples_with_maia_get_mmmp() -> None:
    rows = samples_from_payload(make_payload(), maia=DummyMaia())
    assert all(row.mmmp == 0.75 for row in rows)


def test_samples_without_maia_have_mmmp_none() -> None:
    rows = samples_from_payload(make_payload())
    assert all(row.mmmp is None for row in rows)


def test_blunder_flag_is_cp_loss_threshold() -> None:
    evals = [0, 0, 0, 0, 0, 0] + [0] * 9
    rows = samples_from_payload(make_payload(evals))
    # Ровные оценки: ни blunder, ни breaking.
    assert all(not row.is_blunder and not row.is_breaking for row in rows)


def test_chronological_split_keeps_games_whole() -> None:
    samples = []
    for index in range(10):
        samples += [make_sample(f"g{index}", f"2026-01-{index + 1:02d}") for _ in range(3)]
    split = chronological_split(samples, test_fraction=0.2)
    assert_disjoint(split.train, split.test)
    assert split.test_games == ("g8", "g9")  # самые новые партии
    assert len(split.test) == 6 and len(split.train) == 24
    assert {s.game_id for s in split.train} == {f"g{i}" for i in range(8)}


def test_group_kfold_has_no_game_leak() -> None:
    samples = []
    for index in range(12):
        samples += [make_sample(f"g{index}", f"2026-02-{index + 1:02d}") for _ in range(2)]
    folds = group_kfold(samples, k=4)
    assert len(folds) == 4
    for train, test in folds:
        assert_disjoint(train, test)
    all_test_games = [s.game_id for _, test in folds for s in test]
    assert len(set(all_test_games)) == 12  # каждая партия ровно в одном тестовом фолде
    assert all(all_test_games.count(game) == 2 for game in set(all_test_games))


def test_jsonl_roundtrip_and_stats(tmp_path) -> None:
    rows = samples_from_payload(make_payload())
    target = tmp_path / "dataset.jsonl"
    assert write_jsonl(target, rows) == len(rows)
    loaded = read_jsonl(target)
    assert loaded == rows
    stats = dataset_stats(rows)
    assert stats["rows"] == len(rows) and stats["games"] == 1
    assert stats["breaking"] == 1
