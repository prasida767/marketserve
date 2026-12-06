
from pathlib import Path

import duckdb


PROJECT_ROOT = Path(__file__).resolve().parents[1]

PARQUET_DIR = (
    PROJECT_ROOT / "data" / "generated"
    / "parquet" / "trades"
)

files = list(PARQUET_DIR.rglob("*.parquet"))

if not files:
    raise FileNotFoundError(
        f"No Parquet files found in {PARQUET_DIR}"
    )

parquet_pattern = str(
    PARQUET_DIR / "trade_date=*" / "*.parquet"
).replace("'", "''")

SCENARIOS = {
    "single_date": ("2026-01-05", "2026-01-05"),
    "five_dates": ("2026-01-05", "2026-01-09"),
    "ten_dates": ("2026-01-05", "2026-01-16"),
}


def main():

    connection = duckdb.connect(":memory:")

    print("DuckDB version:", duckdb.__version__)
    print("Parquet files:", len(files))

    total = connection.execute(f"""
        SELECT COUNT(*)
        FROM read_parquet(
            '{parquet_pattern}',
            hive_partitioning = true
        )
    """).fetchone()[0]

    print("Total trades:", total)

    for name, (start_date, end_date) in SCENARIOS.items():

        print(f"\n{'=' * 60}")
        print(f"SCENARIO: {name}")
        print(f"{'=' * 60}")

        query = f"""
            SELECT
                tradeId,
                symbol,
                price,
                quantity,
                "timestamp"
            FROM read_parquet(
                '{parquet_pattern}',
                hive_partitioning = true
            )
            WHERE trade_date
                BETWEEN DATE '{start_date}'
                AND DATE '{end_date}'
              AND symbol = 'AAPL'
            ORDER BY "timestamp", tradeId
            LIMIT 100
        """

        result = connection.execute(
            "EXPLAIN ANALYZE " + query
        ).fetchone()

        print(result[1])

    connection.close()


if __name__ == "__main__":
    main()
