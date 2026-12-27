"""M4: собрать датасет из выгрузки payload-ов и посчитать честную валидацию.

С Maia-2 (MMMP): добавьте `--maia --maia-game-type rapid --maia-model-dir <папка с весами>`.
Веса скачиваются при первом запуске (rapid ~280 МБ); без них MMMP = None.

Пример:
  python scripts/validate_m4.py --payloads ..\\..\\.tmp\\payloads_d14w7.json \
      --dataset ..\\..\\.tmp\\dataset_d14w7.jsonl --report ..\\..\\.tmp\\validation_d14w7.json \
      --maia --maia-model-dir ..\\..\\.tmp\\maia2_models --maia-game-type rapid
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from chess_analyzer.dataset.build import samples_from_payloads  # noqa: E402
from chess_analyzer.dataset.io import dataset_stats, write_jsonl  # noqa: E402
from chess_analyzer.engine.maia import MaiaConfig, MaiaUnavailable, load_maia  # noqa: E402
from chess_analyzer.models.evaluation import evaluate_dataset  # noqa: E402
from chess_analyzer.residual.baseline import ResidualBaseline  # noqa: E402


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--payloads", required=True, help="JSON: [{played_at, payload}, ...]")
    parser.add_argument("--dataset", required=False, help="куда сохранить JSONL датасета")
    parser.add_argument("--report", required=False, help="куда сохранить JSON отчёта")
    parser.add_argument("--maia", action="store_true", help="посчитать MMMP через Maia-2")
    parser.add_argument("--maia-game-type", default="rapid", choices=("rapid", "blitz"))
    parser.add_argument("--maia-model-dir", default="maia2_models")
    parser.add_argument("--maia-device", default="cpu")
    args = parser.parse_args()

    raw = json.loads(Path(args.payloads).read_text(encoding="utf-8-sig"))
    payloads = [item["payload"] for item in raw]
    dates = {item["payload"]["game_id"]: (item.get("played_at") or "")[:10] for item in raw}

    policy = None
    maia_error = None
    if args.maia:
        try:
            policy = load_maia(
                MaiaConfig(
                    game_type=args.maia_game_type,
                    model_dir=args.maia_model_dir,
                    device=args.maia_device,
                )
            )
        except MaiaUnavailable as exc:
            maia_error = str(exc)
            print("Maia недоступна:", exc, file=sys.stderr)

    samples = samples_from_payloads(payloads, dates, maia=policy)
    if args.dataset:
        write_jsonl(args.dataset, samples)

    has_mmmp = bool(samples) and all(sample.mmmp is not None for sample in samples)
    features = ("cp_loss", "delta_s", "mmmp") if has_mmmp else ("cp_loss", "delta_s")
    report = evaluate_dataset(samples, features=features)

    baseline = ResidualBaseline().fit(samples)
    residuals = [r for s in samples if (r := baseline.residual(s)) is not None]
    report["residual_baseline"] = {
        "rows_with_baseline": len(residuals),
        "mean_residual_cp": round(sum(residuals) / len(residuals), 2) if residuals else None,
        "phases": sorted({s.phase for s in samples}),
    }
    report["dataset"] = dataset_stats(samples)
    report["maia"] = {
        "enabled": policy is not None,
        "game_type": args.maia_game_type if policy is not None else None,
        "error": maia_error,
        "mmmp_rows": sum(1 for sample in samples if sample.mmmp is not None),
    }

    if args.report:
        Path(args.report).parent.mkdir(parents=True, exist_ok=True)
        Path(args.report).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
