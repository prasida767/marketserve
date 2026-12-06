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

    number_of_days = (rows + rows_per_day -1) // rows_per_day

    trading_days = []

    current_day = start_time
    while len(trading_days) < number_of_days:
        # Monday = 0, Sunday = 6
        if current_day.weekday() < 5:
            trading_days.append(current_day)
        current_day += timedelta(days=1)   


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

            day_index = i // rows_per_day

            position_in_day = i % rows_per_day

            timestamp = trading_days[day_index] + timedelta(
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

    args = parser.parse_args()

    if args.rows <= 0:
        parser.error("--rows must be greater than zero")

    if args.rows_per_day <= 0:
        parser.error("--rows-per-day must be greater than zero")

    project_root = Path(__file__).resolve().parents[1]

    output_path = (
        project_root / "data" / "generated" / "trades.csv"
    )

    generate_trades(args.rows, args.seed, output_path, args.rows_per_day)