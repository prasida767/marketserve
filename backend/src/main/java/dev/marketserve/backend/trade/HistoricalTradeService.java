
package dev.marketserve.backend.trade;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@Service
public class HistoricalTradeService {

    private final HistoricalTradeRepository repository;

    // Constructor injection
    public HistoricalTradeService(
            HistoricalTradeRepository repository
    ) {
        this.repository = repository;
    }

    // 1. Single-date query
    public List<Trade> getTrades(
            String symbol,
            LocalDate date,
            int limit
    ) {
        return getTrades(symbol, date, date, limit);
    }

    // 2. Date-range query
    public List<Trade> getTrades(
            String symbol,
            LocalDate from,
            LocalDate to,
            int limit
    ) {
        String normalizedSymbol =
                symbol.trim().toUpperCase(Locale.ROOT);

        return repository.findTrades(
                normalizedSymbol,
                from,
                to,
                limit
        );
    }

    // 3. Cursor-based pagination
    public TradePage getTradesPage(
            String symbol,
            LocalDate from,
            LocalDate to,
            int limit,
            String after
    ) {

        if (limit < 1 || limit > 1000) {
            throw new IllegalArgumentException(
                    "Limit must be between 1 and 1000"
            );
        }

        String normalizedSymbol =
                symbol.trim().toUpperCase(Locale.ROOT);

        TradeCursor cursor = TradeCursor.decode(
                after,
                normalizedSymbol,
                from,
                to
        );

        // Fetch an additional record to detect
        // whether another page exists.
        List<Trade> results = repository.findTradesAfter(
                normalizedSymbol,
                from,
                to,
                cursor,
                limit + 1
        );

        boolean hasMore = results.size() > limit;

        List<Trade> pageTrades = List.copyOf(
                results.subList(
                        0,
                        Math.min(limit, results.size())
                )
        );

        String nextCursor = null;

        if (hasMore) {
            Trade lastTrade =
                    pageTrades.get(pageTrades.size() - 1);

            nextCursor = TradeCursor.encode(
                    lastTrade,
                    normalizedSymbol,
                    from,
                    to
            );
        }

        return new TradePage(pageTrades, nextCursor);
    }
}
