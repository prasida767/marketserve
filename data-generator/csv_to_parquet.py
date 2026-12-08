import argparse
import csv
from collections import defaultdict
from datetime import datetime, timezone
from decimal import Decimal
from itertools import islice
from pathlib import Path
from tempfile import TemporaryDirectory


import pyarrow as pa
import pyarrow.parquet as pq


SCHEMA = pa.schema([
    ("tradeId", pa.string()),
    ("symbol", pa.string()),
    ("price", pa.decimal128(18, 2)),
    ("quantity", pa.int64()),
    ("timestamp", pa.timestamp("us", tz="UTC"))
])

BATCH_SIZE = 100_000


def convert_csv_to_parquet(input_path: Path, output_dir: Path):
    if output_dir.exists():
        raise FileExistsError(
            f"{output_dir} already exists. "
            "Remove the generated output before rerunning."
        )

    output_dir.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=output_dir.parent) as temporary:
        staging = Path(temporary) / "trades"
        staging.mkdir()
        count = write_partitions(input_path, staging)
        if count == 0:
            raise ValueError("CSV contains no trades")
        staging.rename(output_dir)
        return count


def write_partitions(input_path: Path, output_dir: Path):
    total_rows = 0
    file_counts = defaultdict(int)

    with input_path.open(newline="", encoding="utf-8") as file:
        reader = csv.DictReader(file)

        while batch := list(islice(reader, BATCH_SIZE)):
            partitions = defaultdict(list)

            for row in batch:
                timestamp = datetime.fromisoformat(
                    row["timestamp"].replace("Z", "+00:00")
                )

                if timestamp.utcoffset() is None:
                    raise ValueError("Timestamp must include a timezone")

                trade_date = timestamp.astimezone(timezone.utc).date().isoformat()

                partitions[trade_date].append({
                    "tradeId": row["tradeId"],
                    "symbol": row["symbol"],
                    "price": Decimal(row["price"]),
                    "quantity": int(row["quantity"]),
                    "timestamp": timestamp,
                })

            for trade_date, records in partitions.items():
                partition_dir = (
                    output_dir / f"trade_date={trade_date}"
                )
                partition_dir.mkdir(parents=True, exist_ok=True)

                table = pa.Table.from_pylist(
                    records,
                    schema=SCHEMA,
                )

                file_number = file_counts[trade_date]

                output_file = (
                    partition_dir / 
                    f"part-{file_number:05d}.parquet"
                )

                pq.write_table(
                    table,
                    output_file,
                    compression="zstd",
                    row_group_size=50_000,
                )

                file_counts[trade_date] += 1
                total_rows += len(records)

    return total_rows


if __name__ == "__main__":
    project_root = Path(__file__).resolve().parents[1]

    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=project_root / "data/generated/trades.csv")
    parser.add_argument("--output", type=Path, default=project_root / "data/generated/parquet/trades")
    args = parser.parse_args()

    count = convert_csv_to_parquet(args.input, args.output)

    print(f"Converted {count:,} trades to Parquet at {args.output}")
