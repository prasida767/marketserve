
package dev.marketserve.backend.trade;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HistoricalTradeRepositoryTest {

    @TempDir
    Path tempDir;

    private Path parquetDirectory;

    private HistoricalTradeRepository repository;

    /**
     * Runs before each test.
     *
     * Creates temporary Parquet files containing
     * four known trades across two trading dates.
     */
    @BeforeEach
    void setUp() throws Exception {

        parquetDirectory = tempDir.resolve("trades");

        Files.createDirectories(
                parquetDirectory.resolve("trade_date=2026-01-05")
        );

        Files.createDirectories(
                parquetDirectory.resolve("trade_date=2026-01-06")
        );

        try (
                Connection connection =
                        DriverManager.getConnection("jdbc:duckdb:");

                Statement statement = connection.createStatement()
        ) {

            // Create an in-memory table for test data.
            statement.execute("""
                    CREATE TABLE fixture_trades (
                        tradeId VARCHAR,
                        symbol VARCHAR,
                        price DECIMAL(18, 2),
                        quantity BIGINT,
                        "timestamp" TIMESTAMPTZ,
                        trade_date DATE
                    )
                    """);

            // Insert four predictable test records.
            statement.execute("""
                    INSERT INTO fixture_trades VALUES

                    ('T-002', 'AAPL', 194.82, 20,
                     TIMESTAMPTZ '2026-01-05 09:30:00+00',
                     DATE '2026-01-05'),

                    ('T-001', 'AAPL', 194.81, 50,
                     TIMESTAMPTZ '2026-01-05 09:30:00+00',
                     DATE '2026-01-05'),

                    ('T-003', 'MSFT', 420.25, 40,
                     TIMESTAMPTZ '2026-01-05 09:35:00+00',
                     DATE '2026-01-05'),

                    ('T-004', 'AAPL', 196.10, 75,
                     TIMESTAMPTZ '2026-01-06 09:30:00+00',
                     DATE '2026-01-06')
                    """);

            // Write separate Parquet files for each date.
            writePartition(
                    statement,
                    LocalDate.parse("2026-01-05")
            );

            writePartition(
                    statement,
                    LocalDate.parse("2026-01-06")
            );
        }

        // Create the repository using our test dataset.
        repository = new HistoricalTradeRepository(
                parquetDirectory.toString()
        );
    }

    /**
     * Exports trades for one date into a Parquet file.
     */
    private void writePartition(
            Statement statement,
            LocalDate date
    ) throws SQLException {

        Path outputFile = parquetDirectory
                .resolve("trade_date=" + date)
                .resolve("part-00000.parquet");

        String escapedPath = outputFile.toString()
                .replace("'", "''");

        String sql = """
                COPY (
                    SELECT
                        tradeId,
                        symbol,
                        price,
                        quantity,
                        "timestamp"
                    FROM fixture_trades
                    WHERE trade_date = DATE '%s'
                )
                TO '%s' (FORMAT PARQUET)
                """.formatted(date, escapedPath);

        statement.execute(sql);
    }

    /**
     * Test 1:
     * Verify symbol filtering and chronological ordering.
     */
    @Test
    void shouldFilterBySymbolAndDateInCorrectOrder() {

        List<Trade> trades = repository.findTrades(
                "AAPL",
                LocalDate.parse("2026-01-05"),
                10
        );

        assertEquals(2, trades.size());

        assertEquals("T-001", trades.get(0).tradeId());
        assertEquals("T-002", trades.get(1).tradeId());

        assertTrue(
                trades.stream()
                        .allMatch(trade ->
                                trade.symbol().equals("AAPL"))
        );
    }

    /**
     * Test 2:
     * Verify that SQL LIMIT is respected.
     */
    @Test
    void shouldRespectQueryLimit() {

        List<Trade> trades = repository.findTrades(
                "AAPL",
                LocalDate.parse("2026-01-05"),
                1
        );

        assertEquals(1, trades.size());

        assertEquals("T-001", trades.get(0).tradeId());
    }

    /**
     * Test 3:
     * Verify that only records from the requested
     * trading date are returned.
     */
    @Test
    void shouldOnlyReturnTradesForRequestedDate() {

        List<Trade> trades = repository.findTrades(
                "AAPL",
                LocalDate.parse("2026-01-06"),
                10
        );

        assertEquals(1, trades.size());

        assertEquals("T-004", trades.get(0).tradeId());
    }

    /**
     * Test 4:
     * Verify exact decimal price and UTC timestamp.
     */
    @Test
    void shouldPreservePriceAndTimestamp() {

        List<Trade> trades = repository.findTrades(
                "AAPL",
                LocalDate.parse("2026-01-05"),
                10
        );

        assertFalse(trades.isEmpty());

        Trade firstTrade = trades.get(0);

        assertEquals(
                new BigDecimal("194.81"),
                firstTrade.price()
        );

        assertEquals(
                Instant.parse("2026-01-05T09:30:00Z"),
                firstTrade.timestamp()
        );

        assertEquals(50L, firstTrade.quantity());
    }

    /**
     * Test 5:
     * Verify that a query with no matching trades
     * returns an empty list.
     */
    @Test
    void shouldReturnEmptyListWhenNoTradesMatch() {

        List<Trade> trades = repository.findTrades(
                "NVDA",
                LocalDate.parse("2026-01-05"),
                10
        );

        assertTrue(trades.isEmpty());
    }

     // TEST 6: Query across multiple dates
    @Test 
    void shouldReturnTradesAcrossDateRange() {
        List<Trade> trades = repository.findTrades(
            "AAPL",
            LocalDate.parse("2026-01-05"),
            LocalDate.parse("2026-01-06"),
            10
        );

        assertEquals(3, trades.size());

        assertEquals("T-001", trades.get(0).tradeId());
        assertEquals("T-002", trades.get(1).tradeId());
        assertEquals("T-004", trades.get(2).tradeId());
    }

    // TEST 7: Limit across multiple dates
    @Test 
    void shouldRespectLimitAcrossDateRange() {
        List<Trade> trades = repository.findTrades(
            "AAPL",
            LocalDate.parse("2026-01-05"),
            LocalDate.parse("2026-01-06"),
            2
        );

        assertEquals(2, trades.size());

        assertEquals("T-001", trades.get(0).tradeId());
        assertEquals("T-002", trades.get(1).tradeId());
    }

    // TEST 8: Range without matching trades
    @Test 
    void shouldReturnEmptyListForDateRangeWithNoTrades() {
        List<Trade> trades = repository.findTrades(
            "AAPL",
            LocalDate.parse("2026-01-07"),
            LocalDate.parse("2026-01-08"),
            10
        );

        assertTrue(trades.isEmpty());
    }

    // Test 9: Verify that the cursor-based pagination works correctly
    @Test 
    void shouldPaginateAcrossDatesWithoutDuplicates(){
        HistoricalTradeService service = new HistoricalTradeService(repository);

        LocalDate from = LocalDate.parse("2026-01-05");
        LocalDate to = LocalDate.parse("2026-01-06");  
        
        // First page
        TradePage first = service.getTradesPage(
            "AAPL", from, to, 1, null
        );

        assertEquals(1, first.trades().size());
        assertEquals("T-001", first.trades().get(0).tradeId());
        assertNotNull(first.nextCursor());

        // Second page
        TradePage second = service.getTradesPage(
            "AAPL", from, to, 1, first.nextCursor()
        );

        assertEquals(1, second.trades().size());
        assertEquals("T-002", second.trades().get(0).tradeId());
        assertNotNull(second.nextCursor());

        // Third and final page
        TradePage third = service.getTradesPage(
            "AAPL", from, to, 1, second.nextCursor()
        );     
        assertEquals(1, third.trades().size());
        assertEquals("T-004", third.trades().get(0).tradeId());
        assertNull(third.nextCursor());
    }

    @Test
    void shouldReturnEmptyPageForAnEmptyDataset() throws Exception {
        Path empty = Files.createDirectory(tempDir.resolve("empty"));
        HistoricalTradeService service = new HistoricalTradeService(
                new HistoricalTradeRepository(empty.toString()));
        LocalDate date = LocalDate.parse("2026-01-05");

        assertEquals(new TradePage(List.of(), null), service.getTradesPage("AAPL", date, date, 1, null));
    }

    @Test 
    void shouldRejectInvalidCursor(){
        HistoricalTradeService service = new HistoricalTradeService(repository);

        LocalDate from = LocalDate.parse("2026-01-05");
        LocalDate to = LocalDate.parse("2026-01-06");  

        assertThrows(
            IllegalArgumentException.class,
            () -> service.getTradesPage(
                "AAPL", from, to, 1, "invalid-cursor"
            )
        );
    }

    @Test
    void shouldRejectCursorTimestampOutsideSupportedRange() {
        LocalDate date = LocalDate.parse("2026-01-05");
        Trade trade = new Trade("T-001", "AAPL", BigDecimal.ONE, 1, Instant.MAX);
        String cursor = TradeCursor.encode(trade, "AAPL", date, date);

        assertThrows(IllegalArgumentException.class, () -> TradeCursor.decode(cursor, "AAPL", date, date));
    }

    @Test 
    void shouldRejectCursorUsedWithDifferentSymbol(){
        HistoricalTradeService service = new HistoricalTradeService(repository);

        LocalDate from = LocalDate.parse("2026-01-05");
        LocalDate to = LocalDate.parse("2026-01-06");  
        
        // Get a valid cursor for AAPL
        TradePage first = service.getTradesPage(
            "AAPL", from, to, 1, null
        );

        assertNotNull(first.nextCursor());

        assertThrows(
            IllegalArgumentException.class,
            () -> service.getTradesPage(
                "MSFT", from, to, 1, first.nextCursor()
            )
        );
    }

}
