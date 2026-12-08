import csv
import unittest
from datetime import datetime, timezone
from decimal import Decimal
from pathlib import Path
from tempfile import TemporaryDirectory

import pyarrow.parquet as pq

from csv_to_parquet import convert_csv_to_parquet
from generate_trades import generate_trades
from stream_trades import trade_events


class PipelineTest(unittest.TestCase):
    def test_seeded_csv_and_partitioned_parquet(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            first, second = root / "first.csv", root / "second.csv"
            generate_trades(7, 42, first, 1)
            generate_trades(7, 42, second, 1)
            self.assertEqual(first.read_bytes(), second.read_bytes())
            with first.open(newline="", encoding="utf-8") as source:
                rows = list(csv.DictReader(source))
            self.assertTrue(rows[5]["timestamp"].startswith("2026-01-12"))

            output = root / "trades"
            self.assertEqual(convert_csv_to_parquet(first, output), 7)
            table = pq.ParquetFile(output / "trade_date=2026-01-05/part-00000.parquet").read()
            self.assertEqual(table.column("price")[0].as_py(), Decimal(rows[0]["price"]))

    def test_failed_conversion_leaves_no_dataset(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "bad.csv"
            source.write_text("tradeId,symbol,price,quantity,timestamp\n1,AAPL,1.00,1,2026-01-05\n")
            output = root / "trades"
            with self.assertRaisesRegex(ValueError, "timezone"):
                convert_csv_to_parquet(source, output)
            self.assertFalse(output.exists())

    def test_reproducible_live_events(self):
        start = datetime(2026, 1, 5, tzinfo=timezone.utc)
        expected = list(trade_events(4, 42, "test", start))
        self.assertEqual(expected, list(trade_events(4, 42, "test", start)))
        self.assertEqual(len({event["tradeId"] for event in expected}), 4)
        self.assertEqual(expected[0]["timestamp"], start.isoformat())
