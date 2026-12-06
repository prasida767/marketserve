
from pathlib import Path
import duckdb
import random
import statistics
import time
import math

ROOT = Path(__file__).resolve().parents[1]

PARQUET_DIR = (
    ROOT / "data" / "generated" / "parquet" / "trades"
)

pattern = str(
    PARQUET_DIR / "trade_date=*" / "*.parquet"
).replace("'", "''")

source = (
    f"read_parquet('{pattern}', hive_partitioning = true)"
)

QUERIES = {
    "partition_filter": f"""
        SELECT COUNT(*)
        FROM {source}
        WHERE trade_date = DATE '2026-01-05'
          AND symbol = 'AAPL'
    """,

    "timestamp_filter": f"""
        SELECT COUNT(*)
        FROM {source}
        WHERE "timestamp" >=
              TIMESTAMPTZ '2026-01-05 00:00:00+00'
          AND "timestamp" <
              TIMESTAMPTZ '2026-01-06 00:00:00+00'
          AND symbol = 'AAPL'
    """
}

RUNS = 30

def p95(values):
    ordered = sorted(values)
    index = math.ceil(0.95 * len(ordered)) - 1
    return ordered[index]


def main():
    connection = duckdb.connect(":memory:")

    print("DuckDB version:", duckdb.__version__)

    # Verify correctness and inspect execution plans.
    counts = {}

    for name, query in QUERIES.items():
        counts[name] = connection.execute(
            query
        ).fetchone()[0]

        print(f"\n{'=' * 50}")
        print(name)
        print("Matching trades:", counts[name])

        plan = connection.execute(
            "EXPLAIN ANALYZE " + query
        ).fetchone()[1]

        print(plan)

    assert len(set(counts.values())) == 1, (
        "The queries returned different counts"
    )

    # Warm up both query paths.
    for _ in range(5):
        for query in QUERIES.values():
            connection.execute(query).fetchone()

    measurements = {
        name: [] for name in QUERIES
    }

    rng = random.Random(42)

    # Vary execution order to reduce order-related bias.
    for _ in range(RUNS):
        scenarios = list(QUERIES.items())
        rng.shuffle(scenarios)

        for name, query in scenarios:
            start = time.perf_counter()

            connection.execute(query).fetchone()

            elapsed_ms = (
                time.perf_counter() - start
            ) * 1000

            measurements[name].append(elapsed_ms)

    print("\n===== RESULTS =====")

    for name, values in measurements.items():
        print(f"\n{name}")
        print(f"p50: {statistics.median(values):.3f} ms")
        print(f"p95: {p95(values):.3f} ms")

    connection.close()


if __name__ == "__main__":
    main()
