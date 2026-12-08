import argparse
import json
import math
import statistics
import time
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlencode
from urllib.request import urlopen


def request(base_url, endpoint, params):
    url = f"{base_url}{endpoint}?{urlencode(params)}"
    with urlopen(url, timeout=10) as response:
        return json.load(response)


def percentile(samples, fraction):
    ordered = sorted(samples)
    return ordered[math.ceil(fraction * len(ordered)) - 1]


def benchmark(run, workers, duration):
    def worker(deadline):
        latencies, errors = [], 0
        first_error = None
        while time.perf_counter() < deadline:
            start = time.perf_counter()
            try:
                run()
            except (OSError, ValueError, TypeError, KeyError) as error:
                errors += 1
                if first_error is None:
                    first_error = str(error)
            else:
                latencies.append((time.perf_counter() - start) * 1000)
        return latencies, errors, first_error

    run()
    with ThreadPoolExecutor(max_workers=workers) as executor:
        start = time.perf_counter()
        deadline = start + duration
        futures = [executor.submit(worker, deadline) for _ in range(workers)]
        results = [future.result() for future in futures]
        elapsed = time.perf_counter() - start

    samples = [latency for latencies, _, _ in results for latency in latencies]
    errors = sum(count for _, count, _ in results)
    completed = len(samples) + errors
    result = {
        "workers": workers,
        "seconds": round(elapsed, 2),
        "successes": len(samples),
        "errors": errors,
        "error_rate_pct": round(100 * errors / completed, 2) if completed else None,
        "requests_per_second": round(len(samples) / elapsed, 2),
    }
    if samples:
        result.update(p50_ms=round(statistics.median(samples), 2),
                      p95_ms=round(percentile(samples, .95), 2),
                      p99_ms=round(percentile(samples, .99), 2))
    if errors:
        result["first_error"] = next(error for _, _, error in results if error is not None)
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", default="http://localhost:8080")
    parser.add_argument("--from", dest="start", default="2026-01-05")
    parser.add_argument("--to", dest="end", default="2026-01-16")
    parser.add_argument("--symbol", default="AAPL")
    parser.add_argument("--limit", type=int, default=100)
    parser.add_argument("--workers", type=int, nargs="+", default=[1, 4, 8])
    parser.add_argument("--seconds", type=float, default=5)
    args = parser.parse_args()
    if not math.isfinite(args.seconds) or args.seconds < 1 or min(args.workers) < 1:
        parser.error("seconds must be at least 1 and workers must be positive")
    if not 1 <= args.limit <= 1000:
        parser.error("limit must be in 1..1000")

    endpoint = "/api/v1/historical/trades"
    single = dict(symbol=args.symbol, date=args.start, limit=args.limit)
    date_range = {"symbol": args.symbol, "from": args.start, "to": args.end, "limit": args.limit}

    first_page = request(args.url, endpoint + "/page", date_range)
    cursor = first_page["nextCursor"]
    if not cursor:
        parser.error("the dataset must contain more than one page for the selected filters")
    scenarios = {
        "single_date": (endpoint, single),
        "date_range": (endpoint, date_range),
        "cursor_second_page": (endpoint + "/page", dict(date_range, after=cursor)),
    }

    failed = False
    for label, (path, params) in scenarios.items():
        def run():
            payload = request(args.url, path, params)
            trades = payload["trades"] if isinstance(payload, dict) else payload
            if not isinstance(trades, list) or not 1 <= len(trades) <= args.limit:
                raise ValueError("Unexpected trade result")

        for _ in range(5):
            run()
        for workers in args.workers:
            result = benchmark(run, workers, args.seconds)
            print(json.dumps({"scenario": label, **result}), flush=True)
            failed |= bool(result["errors"]) or result["successes"] == 0
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
