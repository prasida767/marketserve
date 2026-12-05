package dev.marketserve.backend.trade;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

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

@Repository
public class HistoricalTradeRepository {

    private final Path parquetDirectory;

    public HistoricalTradeRepository(
            @Value("${marketserve.data.parquet-dir}") String path
    ) {
        this.parquetDirectory = Path.of(path)
                .toAbsolutePath()
                .normalize();
    }

    public List<Trade> findTrades(String symbol, LocalDate date, int limit){
        return findTrades(symbol, date, date, limit);
    }

    public List<Trade> findTrades(
        String symbol,
        LocalDate from,
        LocalDate to,
        int limit
) {
    return findTradesAfter(
            symbol,
            from,
            to,
            null,
            limit
    );
}

    public List<Trade> findTradesAfter(
        String symbol,
        LocalDate from,
        LocalDate to,
        TradeCursor cursor,
        int limit
    ){
        if(!Files.isDirectory(parquetDirectory)){
                throw new IllegalStateException(
                        "Parquet directory not found: " + parquetDirectory
                );
        }

        String parquetPattern = parquetDirectory
                .resolve("trade_date=*")
                .resolve("*.parquet")
                .toString();
        
        String escapedPath = parquetPattern.replace("'", "''");

        StringBuilder sql = new StringBuilder(
                """
                SELECT tradeId, symbol, price, quantity, "timestamp"
                FROM read_parquet('%s', hive_partitioning = true)
                WHERE trade_date BETWEEN ? AND ?
                  AND symbol = ?
                """.formatted(escapedPath));
        
        // Only add the cursor condition for subsequent pages.
        if (cursor != null) {
                sql.append("""
                        AND (
                                "timestamp" > CAST(? AS TIMESTAMPTZ)
                                OR (
                                "timestamp" = CAST(? AS TIMESTAMPTZ)
                                AND tradeId > ?
                                )
                        )
            """);
}

        sql.append("""
                ORDER BY "timestamp", tradeId
                LIMIT ?
                """);
        
        List<Trade> trades = new ArrayList<>();

        try(
                Connection connection = DriverManager.getConnection("jdbc:duckdb:");
                PreparedStatement statement = connection.prepareStatement(sql.toString())
        ){
                int index = 1;
                statement.setObject(index++, from);
                statement.setObject(index++, to);
                statement.setString(index++, symbol);

                if(cursor != null){
                        String timestamp = cursor.timestamp().toString();
                        statement.setString(index++, timestamp);
                        statement.setString(index++, timestamp);
                        statement.setString(index++, cursor.tradeId());
                }
                statement.setInt(index, limit);

                try(
                        ResultSet resultSet = statement.executeQuery()
                ){
                        while(resultSet.next()){
                                Trade trade = new Trade(
                                        resultSet.getString("tradeId"),
                                        resultSet.getString("symbol"),
                                        resultSet.getBigDecimal("price"),
                                        resultSet.getLong("quantity"),
                                        resultSet.getTimestamp("timestamp")
                                                .toInstant()
                                );
                                trades.add(trade);
                        }
                }

        } catch(SQLException e){
                throw new IllegalStateException(
                        "Failed to query historical trades", e
                );
        }
        return trades;
    }
}