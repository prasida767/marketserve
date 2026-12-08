import argparse
import csv
import random

from datetime import datetime, timedelta, timezone
from pathlib import Path

SYMBOLS = ("AAPL", "MSFT", "NVDA", "GOOGL", "JPM")

INITIAL_PRICES = {
    "AAPL": 19500,
    "MSFT": 42000,
    "NVDA": 13000,
    "GOOGL": 17500,
    "JPM": 21000,
}

def generate_trades(rows: int, seed: int, output:Path, rows_per_day: int):
    rng = random.Random(seed)

    prices = INITIAL_PRICES.copy()

    start_time = datetime(
        2026, 1, 5, 9, 30, tzinfo=timezone.utc
    )

    if rows < 1 or not 1 <= rows_per_day <= 522_000:
        raise ValueError("rows must be positive and rows_per_day must be in 1..522000")

    trading_day = start_time

    output.parent.mkdir(parents=True, exist_ok=True)

    with output.open("w", newline="", encoding="utf-8") as file:
        writer = csv.writer(file)

        writer.writerow([
            "tradeId",
            "symbol",
            "price",
            "quantity",
            "timestamp"
        ])

        for i in range(rows):
            symbol = rng.choice(SYMBOLS)

            # Random price movement in cents
            change = rng.randint(-20, 20)

            prices[symbol] = max(
                1, prices[symbol] + change
            )

            price_cents = prices[symbol]

            price = f"{price_cents // 100}.{price_cents % 100:02d}"

            quantity = rng.randint(1, 10) * 10

            position_in_day = i % rows_per_day

            if i and position_in_day == 0:
                trading_day += timedelta(days=3 if trading_day.weekday() == 4 else 1)

            timestamp = trading_day + timedelta(
                milliseconds=position_in_day * 100
            )

            writer.writerow([
                f"T-{i + 1:08d}",
                symbol,
                price,
                quantity,
                timestamp.isoformat().replace("+00:00", "Z")]
            )

    print(f"Generated {rows} trades at {output}")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()

    parser.add_argument("--rows", type=int, default=1000)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--rows-per-day", type=int, default=100_000)

    parser.add_argument("--output", type=Path)
    args = parser.parse_args()

    if args.rows <= 0:
        parser.error("--rows must be greater than zero")

    if not 1 <= args.rows_per_day <= 522_000:
        parser.error("--rows-per-day must be in 1..522000")

    project_root = Path(__file__).resolve().parents[1]

    output_path = args.output or (
        project_root / "data" / "generated" / "trades.csv"
    )

    generate_trades(args.rows, args.seed, output_path, args.rows_per_day)
