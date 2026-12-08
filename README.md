# MarketServe

MarketServe serves synthetic historical market data from partitioned Parquet files and consumes simulated live trades from Kafka. It also exposes a small settlement cash-flow simulation for GBP and USD.

## Architecture

```mermaid
flowchart LR
    Generator[Python historical generator] --> CSV[Trade CSV]
    CSV --> Converter[PyArrow converter]
    Converter --> Parquet[UTC date-partitioned Parquet]
    Parquet --> DuckDB[Embedded DuckDB]
    DuckDB --> Historical[Spring Boot historical API]
    Publisher[Python live publisher] --> Kafka[Apache Kafka]
    Kafka --> Consumer[Spring Boot consumer]
    Consumer --> Recent[Bounded in-memory trade store]
    Recent --> Live[Spring Boot live API]
    Scenario[Settlement fixtures and opening cash] --> Liquidity[Spring Boot liquidity API]
```

Python generates trades and PyArrow writes compressed Parquet. The Java 21 application uses Spring MVC for HTTP, DuckDB JDBC for embedded SQL and Spring Kafka for ingestion. Docker Compose runs a local single-broker Kafka cluster. Actuator exposes health and metrics.

## Getting started

Install a JDK 21, Python 3.14 and Docker with Compose. The Maven Wrapper downloads the Maven distribution. Run the following from the repository root on macOS or Linux.

```sh
python3.14 -m venv .venv
source .venv/bin/activate
python -m pip install -r data-generator/requirements.txt

export MARKET_DATA_DIR="$(mktemp -d)"
python data-generator/generate_trades.py --rows 1000 --rows-per-day 500 --seed 42 \
  --output "$MARKET_DATA_DIR/trades.csv"
python data-generator/csv_to_parquet.py --input "$MARKET_DATA_DIR/trades.csv" \
  --output "$MARKET_DATA_DIR/trades"
export MARKETSERVE_PARQUET_DIR="$MARKET_DATA_DIR/trades"

docker compose up -d --wait
(cd backend && ./mvnw verify)
MARKETSERVE_KAFKA_ENABLED=true SERVER_ADDRESS=127.0.0.1 \
  java -jar backend/target/backend-0.0.1-SNAPSHOT.jar
```

For historical and liquidity queries alone, omit the Docker step and `MARKETSERVE_KAFKA_ENABLED=true`. From the repository root in another terminal, publish trades after the backend starts and initializes its topic.

```sh
source .venv/bin/activate
python data-generator/stream_trades.py --count 10 --interval 0 \
  --seed 42 --run-id demo-1 --start 2026-01-05T09:30:00Z
curl -fsS 'http://localhost:8080/api/v1/live/trades?limit=10'
curl -fsS 'http://localhost:8080/actuator/metrics/marketserve.live.trades?tag=outcome:accepted'
```

Repeat the same publish command to exercise duplicate handling, then query the metric with `tag=outcome:duplicate`. Live ingestion is asynchronous, so poll the endpoint or metric until the consumer has processed the events. Use a new run ID for a new event set. To replay the topic from its earliest retained records, restart the app with an unused consumer group. `docker compose stop` stops the local broker.

| Environment variable | Default |
| --- | --- |
| `MARKETSERVE_PARQUET_DIR` | `../data/generated/parquet/trades`, relative to the backend working directory |
| `MARKETSERVE_KAFKA_ENABLED` | `false` |
| `MARKETSERVE_KAFKA_BOOTSTRAP_SERVERS` | `127.0.0.1:9092` |
| `MARKETSERVE_KAFKA_TOPIC` | `marketserve.trades` |
| `MARKETSERVE_KAFKA_GROUP_ID` | `marketserve-live-trades-v1` |
| `MARKETSERVE_OPENING_GBP` | `10000000.00` |
| `MARKETSERVE_OPENING_USD` | `0.00` |

The publisher also reads the bootstrap server and topic settings. Compose supports an alternate host port through `MARKETSERVE_KAFKA_PORT`. Set the bootstrap address accordingly.

## API examples

```sh
curl -fsS 'http://localhost:8080/api/v1/trades?symbol=AAPL'
curl -fsS 'http://localhost:8080/api/v1/historical/trades?symbol=AAPL&date=2026-01-05&limit=2'
curl -fsS 'http://localhost:8080/api/v1/historical/trades?symbol=AAPL&from=2026-01-05&to=2026-01-06'
curl -fsS 'http://localhost:8080/api/v1/historical/trades/page?symbol=AAPL&from=2026-01-05&to=2026-01-06&limit=2'
curl -fsS 'http://localhost:8080/api/v1/liquidity/summary?date=2026-01-07'
curl -fsS 'http://localhost:8080/actuator/health'
```

The original `/api/v1/trades` endpoint serves three fixed fixtures. Historical and live queries return arrays of trade objects with `tradeId`, `symbol`, `price`, `quantity` and `timestamp`. A paginated response wraps the array as `{"trades":[...],"nextCursor":"..."}`. Pass the returned `nextCursor` as the URL-encoded `after` parameter with the same symbol and date range. A `null` cursor marks the last page. Dates are inclusive. Invalid input returns HTTP 400. A configured but empty data directory returns no trades, and a missing directory returns HTTP 503.

The liquidity endpoint returns one object per currency for the supplied date. The GBP scenario includes the following fields.

```json
{
  "currency": "GBP",
  "settlementDate": "2026-01-07",
  "openingCash": 10000000.00,
  "inflows": 3000000.00,
  "outflows": 14000000.00,
  "netCashFlow": -11000000.00,
  "projectedClosingCash": -1000000.00,
  "fundingShortfall": 1000000.00
}
```

## Data model and engineering decisions

- Historical data uses UTC microsecond timestamps and decimal prices. The converter stages the whole dataset before publishing `trade_date=YYYY-MM-DD/part-*.parquet` partitions. DuckDB filters on the Hive partition column, which allows it to skip irrelevant Parquet partitions. A separate JDBC connection per request keeps query state independent at the cost of connection setup.
- Keyset pagination walks the ordered pair `(timestamp, tradeId)` and fetches one extra row to detect a subsequent page. This requires unique trade IDs and a stable dataset for the traversal. The opaque cursor encodes the date range and symbol it belongs to.
- Kafka records are keyed by symbol to keep a symbol's events on one partition. The application creates a three-partition topic when enabled. It commits offsets per record after processing. Malformed events are logged with topic, partition and offset, counted and acknowledged. Unexpected listener errors stop consumption, allowing uncommitted records to be replayed after a restart. The producer uses idempotent publishing and a bounded delivery timeout.
- The live API returns the most recently received trades in reverse processing order. The in-memory store keeps up to 10,000 trade IDs and suppresses duplicates within that window. After a restart the store is empty and the existing group resumes at its committed offsets. Separate replicas using the same group would each see a subset of the traffic.
- Liquidity fixtures represent expected GBP and USD cash obligations for hypothetical sales and purchases. They carry independent synthetic trade references, settlement dates, event timestamps and statuses. The simulation sums expected amounts with `BigDecimal`, counts each eligible flow ID once, and applies each currency's configured opening cash independently for the queried date. Each date starts from the configured opening amount, and settlement obligations come from the fixtures.

## Performance

Generate the 1,000,000-row fixture for the benchmark in a fresh output directory using the quick-start commands with `--rows 1000000 --rows-per-day 100000`. Start the app and run the load generator from the same host.

```sh
python benchmarks/benchmark_api.py --workers 1 4 --seconds 5
```

Local run on 8 December 2026 with 1,000,000 rows across 10 date partitions. Apple M3, 16 GiB RAM, macOS 27.0.1, Java 21.0.13.0.3, DuckDB JDBC 1.5.6.0 and Python 3.14.3. The server and client shared the host, Kafka consumption was disabled, and each scenario returned 100 AAPL trades per request. The range was 5–16 January 2026.

| Scenario | Workers | Seconds | Requests/s | p50 ms | p95 ms | p99 ms | Errors |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Single date | 1 | 5.01 | 120.03 | 8.05 | 9.98 | 11.21 | 0.00% |
| Single date | 4 | 5.01 | 339.77 | 11.07 | 16.58 | 22.14 | 0.00% |
| Date range | 1 | 5.01 | 106.63 | 9.30 | 10.16 | 11.33 | 0.00% |
| Date range | 4 | 5.01 | 258.12 | 14.77 | 22.52 | 31.35 | 0.00% |
| Second page | 1 | 5.00 | 102.33 | 9.65 | 10.97 | 12.69 | 0.00% |
| Second page | 4 | 5.01 | 247.28 | 15.43 | 23.10 | 31.38 | 0.00% |

Four workers increased throughput and raised tail latency in all three scenarios. Range and second-page requests had lower throughput than single-date requests at both tested concurrency levels. These are short local measurements with warmed endpoints and a single synthetic dataset. The historical CSV in `benchmarks/results/` came from the earlier harness, which used the list endpoint for its pagination scenario.

## Testing and CI

```sh
(cd backend && ./mvnw verify)
PYTHONPATH=data-generator python -m unittest discover -s data-generator/tests -v
docker compose config --quiet
```

The Java tests use temporary Parquet fixtures and cover filtering, pagination across equal timestamps, request validation, consumer processing and exact settlement arithmetic. The Python tests cover reproducible generation and conversion. GitHub Actions runs both suites, compiles Python sources and validates the Compose file. The live publishing commands above provide a separate broker integration check.

## Known limitations

The trading calendar skips weekends and has no market holidays. The single local broker and live cache have limited durability. Actuator health reports application status. Check the live outcome counters and historical endpoint to verify their data paths. HTTP and Kafka are configured for local development and have no application authentication. The cash-flow scenario uses fixtures without FX, changing settlement status or holiday-adjusted calendars.

Future work includes durable live state with replay semantics, explicit dataset versioning for historical cursors, and broker integration checks in CI.

AI-assisted tools were used for parts of the implementation, tests and documentation.
