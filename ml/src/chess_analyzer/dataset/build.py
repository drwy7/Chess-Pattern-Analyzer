"""Сборка датасета M4 из payload-ответов ML-ядра (`games[]` из /api/v1/analyze).

Строки — только ходы анализируемого игрока. Признаки: CPL, ΔS, MMMP (пока None).
Метка «надлом» пересчитывается формальным детектором non-immediate blunder по
траектории, а не берётся из старого payload (анализ v2 его не содержал в новом виде).
"""

from __future__ import annotations

from typing import Iterable

import chess

from chess_analyzer.domain.models import PlyEval, Side
from chess_analyzer.domain.phase import classify_phase
from chess_analyzer.engine.maia import HumanMovePolicy, mmmp_score
from chess_analyzer.features.stability import curvature_stability
from chess_analyzer.patterns.breaking_point import detect_breaking_point

from .schema import MoveSample

BLUNDER_CP = 200
MISTAKE_CP = 100
INACCURACY_CP = 50


def _severity(cp_loss: int) -> str | None:
    if cp_loss >= BLUNDER_CP:
        return "blunder"
    if cp_loss >= MISTAKE_CP:
        return "mistake"
    if cp_loss >= INACCURACY_CP:
        return "inaccuracy"
    return None


def samples_from_payload(
    payload: dict,
    *,
    game_date: str | None = None,
    opening_plies: int = 20,
    endgame_major_minor_limit: int = 6,
    maia: HumanMovePolicy | None = None,
    default_elo: int = 1500,
) -> list[MoveSample]:
    """Payload одной партии (GameOut) → строки датасета для ходов игрока.

    `maia` — политика Maia-2 (см. engine/maia.py); если передана, считается MMMP.
    """
    side = payload.get("player_side")
    if side not in {"white", "black"}:
        return []
    moves = payload.get("moves") or []
    evals = payload.get("evals") or []
    fens = payload.get("fens") or []
    if not moves or len(evals) != len(moves) + 1 or len(fens) != len(moves) + 1:
        return []

    player = payload.get("white") if side == "white" else payload.get("black")
    white_elo = payload.get("white_elo")
    black_elo = payload.get("black_elo")
    rating = white_elo if side == "white" else black_elo
    opponent_rating = black_elo if side == "white" else white_elo
    player_side = Side.WHITE if side == "white" else Side.BLACK

    plies: list[PlyEval] = []
    for index, san in enumerate(moves):
        try:
            board = chess.Board(fens[index + 1])
        except ValueError:
            break
        mover = Side.WHITE if index % 2 == 0 else Side.BLACK
        before = int(evals[index])
        after = int(evals[index + 1])
        loss = before - after if mover is Side.WHITE else after - before
        loss = max(0, min(1000, loss))
        plies.append(
            PlyEval(
                ply=index + 1,
                san=san,
                side=mover,
                phase=classify_phase(board, index + 1, opening_plies, endgame_major_minor_limit),
                score_before=before,
                score_after=after,
                cp_loss=loss,
                clock=None,
            )
        )

    if not plies:
        return []

    breaking = detect_breaking_point(tuple(plies), player_side)
    breaking_ply = breaking.ply if breaking is not None else None

    samples: list[MoveSample] = []
    for index, ply in enumerate(plies):
        if ply.side is not player_side:
            continue
        mmmp: float | None = None
        if maia is not None:
            fen_before = fens[index]
            try:
                uci = chess.Board(fen_before).parse_san(ply.san).uci()
            except ValueError:
                uci = None
            if uci is not None:
                mmmp = mmmp_score(
                    maia,
                    fen_before,
                    uci,
                    elo_self=int(rating) if isinstance(rating, int) else default_elo,
                    elo_oppo=int(opponent_rating) if isinstance(opponent_rating, int) else default_elo,
                )
        samples.append(
            MoveSample(
                game_id=str(payload.get("game_id", "")),
                player=str(player or ""),
                game_date=game_date,
                rating=int(rating) if isinstance(rating, int) else None,
                ply=ply.ply,
                move_number=(ply.ply + 1) // 2,
                phase=ply.phase.value,
                side=side,
                cp_loss=ply.cp_loss,
                severity=_severity(ply.cp_loss),
                score_before=ply.score_before,
                score_after=ply.score_after,
                delta_s=curvature_stability(evals, index + 1, side),
                mmmp=mmmp,
                is_blunder=ply.cp_loss >= BLUNDER_CP,
                is_breaking=breaking_ply is not None and ply.ply == breaking_ply,
            )
        )
    return samples


def samples_from_payloads(
    payloads: Iterable[dict],
    dates: dict[str, str] | None = None,
    maia: HumanMovePolicy | None = None,
) -> list[MoveSample]:
    """Несколько payload-ов → единый датасет. `dates` — game_id → ISO-дата."""
    dates = dates or {}
    rows: list[MoveSample] = []
    for payload in payloads:
        game_id = str(payload.get("game_id", ""))
        rows.extend(samples_from_payload(payload, game_date=dates.get(game_id), maia=maia))
    return rows
