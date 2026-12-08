package dev.marketserve.backend.trade;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class HistoricalTradeRepository {

    private final Path parquetDirectory;

    public HistoricalTradeRepository(@Value("${marketserve.data.parquet-dir}") String path) {
        this.parquetDirectory = Path.of(path).toAbsolutePath().normalize();
    }

    public List<Trade> findTrades(String symbol, LocalDate date, int limit) {
        return findTrades(symbol, date, date, limit);
    }

    public List<Trade> findTrades(String symbol, LocalDate from, LocalDate to, int limit) {
        return findTradesAfter(symbol, from, to, null, limit);
    }

    public List<Trade> findTradesAfter(String symbol, LocalDate from, LocalDate to,
                                       TradeCursor cursor, int limit) {
        if (!hasParquetFiles()) {
            return List.of();
        }

        String parquetPattern = parquetDirectory.resolve("trade_date=*").resolve("*.parquet").toString();
        StringBuilder sql = new StringBuilder("""
                SELECT tradeId, symbol, price, quantity, "timestamp"
                FROM read_parquet(?, hive_partitioning = true)
                WHERE trade_date BETWEEN ? AND ?
                  AND symbol = ?
                """);

        if (cursor != null) {
            sql.append("""
                      AND ("timestamp" > CAST(? AS TIMESTAMPTZ)
                           OR ("timestamp" = CAST(? AS TIMESTAMPTZ) AND tradeId > ?))
                    """);
        }

        sql.append("""
                ORDER BY "timestamp", tradeId
                LIMIT ?
                """);

        List<Trade> trades = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection("jdbc:duckdb:");
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            int index = 1;
            statement.setString(index++, parquetPattern);
            statement.setObject(index++, from);
            statement.setObject(index++, to);
            statement.setString(index++, symbol);
            if (cursor != null) {
                String timestamp = cursor.timestamp().toString();
                statement.setString(index++, timestamp);
                statement.setString(index++, timestamp);
                statement.setString(index++, cursor.tradeId());
            }
            statement.setInt(index, limit);

            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    trades.add(new Trade(
                            results.getString("tradeId"),
                            results.getString("symbol"),
                            results.getBigDecimal("price"),
                            results.getLong("quantity"),
                            results.getTimestamp("timestamp").toInstant()));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to query historical trades", e);
        }
        return trades;
    }

    private boolean hasParquetFiles() {
        try (var partitions = Files.newDirectoryStream(parquetDirectory, "trade_date=*")) {
            for (Path partition : partitions) {
                if (Files.isDirectory(partition)) {
                    try (var files = Files.newDirectoryStream(partition, "*.parquet")) {
                        for (Path file : files) {
                            if (Files.isRegularFile(file)) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        } catch (IOException | DirectoryIteratorException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Historical dataset unavailable", e);
        }
    }
}
