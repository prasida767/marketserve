import csv
import json
import math
import statistics
import time
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen, Request

BASE_URL = "http://localhost:8080"

WARMUP_RUNS = 5
MEASURED_RUNS = 30

SCENARIOS = {
    "single_date":{
        "endpoint": "/api/v1/historical/trades",
        "params": {
            "symbol": "AAPL",
            "from": "2026-01-05",
            "to": "2026-01-05",
            "limit": 100
        },
    },
    "five_dates":{
        "endpoint": "/api/v1/historical/trades",
        "params": {
            "symbol": "AAPL",
            "from": "2026-01-05",
            "to": "2026-01-09",
            "limit": 100,
        },
    },
    "ten_dates":{
        "endpoint": "/api/v1/historical/trades",
        "params": {
            "symbol": "AAPL",
            "from": "2026-01-05",
            "to": "2026-01-16",
            "limit": 100,
        },
    },
    "paginated_ten_dates":{
        "endpoint": "/api/v1/historical/trades",
        "params": {
            "symbol": "AAPL",
            "from": "2026-01-05",
            "to": "2026-01-16",
            "limit": 100,
        },
    },
}

def execute_request(endpoint, params):
    url = f"{BASE_URL}{endpoint}?{urlencode(params)}"
    request = Request(url)
    request.add_header("Accept", "application/json")

    start = time.perf_counter()

    with urlopen(request) as response:
        body = response.read()

    elapsed_ms = (time.perf_counter() - start) * 1000 

    payload = json.loads(body)

    # The paginated API returns an object containing trades, while the original API returns a list.
    if isinstance(payload, dict):
        trades = payload["trades"]
    else:
        trades = payload

    if not isinstance(trades, list):
        raise ValueError("Unexpected API response.")

    if not trades:
        raise ValueError("No trades returned. Check the dataset and filters.")

    if len(trades) > params["limit"]:
        raise ValueError("API exceeded the requested limit.")

    return elapsed_ms, len(trades), len(body) 

def percentile(values, percentage):
    ordered = sorted(values)

    index = math.ceil(percentage / 100 * len(ordered)) - 1
    return ordered[max(0, index)]


def benchmark(name, scenario):
    endpoint = scenario["endpoint"]
    params = scenario["params"]

    print(f"\nRunning: {name}")

    # Warm up the JAVA API and underlying query engine.
    for _ in range(WARMUP_RUNS):
        execute_request(endpoint, params)

    measurements = []

    for run in range(1, MEASURED_RUNS + 1):
        latency, records, response_bytes = execute_request(
            endpoint, params
        )
        measurements.append({
            "scenario": name,
            "run": run,
            "latency_ms": round(latency, 3),
            "records": records,
            "response_bytes": response_bytes,
        })
    latencies = [
        item["latency_ms"] for item in measurements
    ]

    print(f"Request: {MEASURED_RUNS}")
    print(f"Records per response:{measurements[0]['records']}")
    print(f"Min latency: {min(latencies):.2f} ms")
    print(f"p50 latency: {statistics.median(latencies):.2f} ms")
    print(f"p95 latency: {percentile(latencies, 95):.2f} ms")
    print(f"Max latency: {max(latencies):.2f} ms")

    return measurements

def main():

    all_measurements = []

    for name, scenario in SCENARIOS.items():
        results = benchmark(name, scenario)

        all_measurements.extend(results)

    output_dir = Path(__file__).resolve().parent / "results"
    output_dir.mkdir(parents=True, exist_ok=True)

    timestamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")

    output_file = output_dir / f"api_baseline_{timestamp}.csv"

    with output_file.open(
        "w", newline="", encoding="utf-8"
    ) as file:
        writer = csv.DictWriter(
            file,
            fieldnames=[
                "scenario",
                "run",
                "latency_ms",
                "records",
                "response_bytes"
            ]
        )
        writer.writeheader()
        writer.writerows(all_measurements)

    print(f"\nSaved benchmark results to: {output_file}")


if __name__ == "__main__":
    main()