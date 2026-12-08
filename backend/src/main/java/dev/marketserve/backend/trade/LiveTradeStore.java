package dev.marketserve.backend.trade;

import java.util.LinkedHashMap;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
class LiveTradeStore {

    private static final int CAPACITY = 10_000;
    private final LinkedHashMap<String, Trade> trades = new LinkedHashMap<>();

    synchronized boolean add(Trade trade) {
        if (trades.putIfAbsent(trade.tradeId(), trade) != null) {
            return false;
        }
        if (trades.size() > CAPACITY) {
            trades.pollFirstEntry();
        }
        return true;
    }

    synchronized List<Trade> recent(String symbol, int limit) {
        return trades.reversed().values().stream()
                .filter(trade -> symbol == null || trade.symbol().equalsIgnoreCase(symbol))
                .limit(limit)
                .toList();
    }
}
