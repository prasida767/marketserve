
import json
import math
import statistics
import time

from concurrent.futures import ThreadPoolExecutor, as_completed
from urllib.parse import urlencode
from urllib.request import urlopen


BASE_URL = "http://localhost:8080"

PARAMS = {
    "symbol": "AAPL",
    "from": "2026-01-05",
    "to": "2026-01-16",
    "limit": 100,
}

REQUESTS_PER_TEST = 120
WORKER_COUNTS = [1, 4, 8, 16]


def execute_request():

    query = urlencode(PARAMS)

    url = (
        f"{BASE_URL}/api/v1/historical/trades"
        f"?{query}"
    )

    start = time.perf_counter()

    with urlopen(url, timeout=15) as response:
        body = response.read()

    elapsed_ms = (
        time.perf_counter() - start
    ) * 1000

    trades = json.loads(body)

    if not isinstance(trades, list):
        raise ValueError("Expected a list of trades")

    if len(trades) != 100:
        raise ValueError(
            f"Expected 100 trades, received {len(trades)}"
        )

    return elapsed_ms


def percentile(values, percentage):

    ordered = sorted(values)

    index = math.ceil(
        len(ordered) * percentage / 100
    ) - 1

    return ordered[max(0, index)]


def run_benchmark(workers):

    print(f"\nConcurrency: {workers} workers")

    latencies = []
    errors = []

    start = time.perf_counter()

    with ThreadPoolExecutor(
        max_workers=workers
    ) as executor:

        futures = [
            executor.submit(execute_request)
            for _ in range(REQUESTS_PER_TEST)
        ]

        for future in as_completed(futures):
            try:
                latency = future.result()
                latencies.append(latency)

            except Exception as e:
                errors.append(str(e))

    duration = time.perf_counter() - start

    completed = len(latencies)

    throughput = completed / duration

    print(f"Successful requests: {completed}")
    print(f"Failed requests: {len(errors)}")
    print(f"Total duration: {duration:.3f} s")

    if latencies:
        print(
            f"p50 latency: "
            f"{statistics.median(latencies):.2f} ms"
        )

        print(
            f"p95 latency: "
            f"{percentile(latencies, 95):.2f} ms"
        )

        print(
            f"Max latency: {max(latencies):.2f} ms"
        )

        print(
            f"Throughput: {throughput:.2f} requests/sec"
        )

    if errors:
        print("First error:", errors[0])


def main():

    print("Warming up API...")

    for _ in range(10):
        execute_request()

    for workers in WORKER_COUNTS:
        run_benchmark(workers)


if __name__ == "__main__":
    main()
