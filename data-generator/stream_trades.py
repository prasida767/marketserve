import argparse
import json
import math
import os
import random
import re
import time
import uuid

from datetime import datetime, timedelta, timezone

from confluent_kafka import Producer

from generate_trades import INITIAL_PRICES, SYMBOLS


def trade_events(count: int, seed: int, run_id: str, start: datetime):
    rng = random.Random(seed)
    prices = INITIAL_PRICES.copy()

    for index in range(count):
        symbol = rng.choice(SYMBOLS)
        cents = prices[symbol] = max(1, prices[symbol] + rng.randint(-20, 20))
        yield {
            "tradeId": f"LIVE-{run_id}-{index + 1}",
            "symbol": symbol,
            "price": f"{cents // 100}.{cents % 100:02d}",
            "quantity": rng.randint(1, 10) * 10,
            "timestamp": (start + timedelta(milliseconds=index * 100)).isoformat(),
        }


def stream_trades(events, interval: float, bootstrap: str, topic: str):
    producer = Producer({
        "bootstrap.servers": bootstrap,
        "enable.idempotence": True,
        "message.timeout.ms": 10_000,
        "allow.auto.create.topics": False,
    })
    delivered = 0
    first_error = None

    def on_delivery(error, _message):
        nonlocal delivered, first_error
        if error is None:
            delivered += 1
        elif first_error is None:
            first_error = str(error)

    try:
        for trade in events:
            payload = json.dumps(trade).encode("utf-8")
            while first_error is None:
                try:
                    producer.produce(topic, key=trade["symbol"].encode("utf-8"),
                                     value=payload, on_delivery=on_delivery)
                    break
                except BufferError:
                    producer.poll(0.1)
            if first_error is not None:
                break
            producer.poll(0)
            if interval:
                time.sleep(interval)
    finally:
        remaining = producer.flush(12)

    if remaining or first_error:
        raise RuntimeError(f"{remaining} pending messages. First delivery error: {first_error}")
    print(f"Delivered {delivered} trades to {topic}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--count", type=int, default=10)
    parser.add_argument("--interval", type=float, default=0.5)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--run-id")
    parser.add_argument("--start", type=datetime.fromisoformat)
    parser.add_argument("--bootstrap", default=os.getenv("MARKETSERVE_KAFKA_BOOTSTRAP_SERVERS", "127.0.0.1:9092"))
    parser.add_argument("--topic", default=os.getenv("MARKETSERVE_KAFKA_TOPIC", "marketserve.trades"))
    args = parser.parse_args()

    if args.count < 1 or not math.isfinite(args.interval) or args.interval < 0:
        parser.error("count must be positive and interval must be finite and nonnegative")
    if args.run_id is not None and not re.fullmatch(r"[A-Za-z0-9_-]{1,48}", args.run_id):
        parser.error("run-id must contain 1 to 48 letters, digits, underscores or hyphens")
    if args.start is not None and args.start.utcoffset() is None:
        parser.error("start must include a timezone")

    start = (args.start or datetime.now(timezone.utc)).astimezone(timezone.utc)
    events = trade_events(args.count, args.seed, args.run_id or uuid.uuid4().hex, start)
    stream_trades(events, args.interval, args.bootstrap, args.topic)
