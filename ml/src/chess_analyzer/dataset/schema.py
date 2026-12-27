"""Схема строки M4-датасета (один ход игрока = один пример)."""

from __future__ import annotations

from dataclasses import asdict, dataclass, fields


@dataclass(frozen=True)
class MoveSample:
    game_id: str
    player: str
    game_date: str | None
    rating: int | None
    ply: int
    move_number: int
    phase: str
    side: str
    cp_loss: int
    severity: str | None
    score_before: int
    score_after: int
    delta_s: float | None
    mmmp: float | None
    is_blunder: bool
    is_breaking: bool

    def to_dict(self) -> dict:
        return asdict(self)

    @classmethod
    def from_dict(cls, data: dict) -> "MoveSample":
        names = {field.name for field in fields(cls)}
        return cls(**{key: value for key, value in data.items() if key in names})
