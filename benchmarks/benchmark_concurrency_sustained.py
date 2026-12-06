
import json
import math
import random
import statistics
import time

from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlencode
from urllib.request import urlopen


BASE_URL = "http://localhost:8080"

PARAMS = {
    "symbol": "AAPL",
    "from": "2026-01-05",
    "to": "2026-01-16",
    "limit": 100,
}

URL = (
    BASE_URL
    + "/api/v1/historical/trades?"
    + urlencode(PARAMS)
)

WORKER_COUNTS = [1, 4, 8, 16]
DURATION_SECONDS = 10
REPEATS = 2


def execute_request():
    start = time.perf_counter()

    with urlopen(URL, timeout=15) as response:
        body = response.read()

    elapsed_ms = (
        time.perf_counter() - start
    ) * 1000

    trades = json.loads(body)

    if not isinstance(trades, list) or len(trades) != 100:
        raise ValueError("Unexpected API response")

    return elapsed_ms


def percentile(values, percentage):
    ordered = sorted(values)

    index = math.ceil(
        len(ordered) * percentage / 100
    ) - 1

    return ordered[max(0, index)]


def worker(deadline):
    latencies = []
    errors = 0
    first_error = None

    while time.perf_counter() < deadline:
        try:
            latency = execute_request()
            latencies.append(latency)

        except Exception as error:
            errors += 1

            if first_error is None:
                first_error = str(error)

    return latencies, errors, first_error


def run_benchmark(workers):
    print(f"\nWorkers: {workers}")

    start = time.perf_counter()
    deadline = start + DURATION_SECONDS

    with ThreadPoolExecutor(max_workers=workers) as executor:
        futures = [
            executor.submit(worker, deadline)
            for _ in range(workers)
        ]

        results = [
            future.result() for future in futures
        ]

    elapsed = time.perf_counter() - start

    latencies = []
    total_errors = 0
    first_error = None

    for samples, errors, error_message in results:
        latencies.extend(samples)
        total_errors += errors

        if first_error is None and error_message:
            first_error = error_message

    completed = len(latencies)
    throughput = completed / elapsed

    print(f"Successful requests: {completed}")
    print(f"Failed requests: {total_errors}")
    print(f"Elapsed time: {elapsed:.2f} seconds")
    print(f"Throughput: {throughput:.2f} req/s")

    if latencies:
        print(
            f"p50: {statistics.median(latencies):.2f} ms"
        )
        print(
            f"p95: {percentile(latencies, 95):.2f} ms"
        )
        print(
            f"p99: {percentile(latencies, 99):.2f} ms"
        )
        print(f"Max: {max(latencies):.2f} ms")

    if first_error:
        print("First error:", first_error)

    return throughput


def main():
    print("Warming up MarketServe...")

    for _ in range(20):
        execute_request()

    rng = random.Random(42)

    for repeat in range(1, REPEATS + 1):
        print(f"\n========== RUN {repeat} ==========")

        order = WORKER_COUNTS.copy()
        rng.shuffle(order)

        for workers in order:
            run_benchmark(workers)


if __name__ == "__main__":
    main()
