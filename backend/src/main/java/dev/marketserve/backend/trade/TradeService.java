package dev.marketserve.backend.trade;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;


@Service
public class TradeService{

    private final List<Trade> trades = List.of(
        new Trade(
            "T-001",
            "AAPL",
            new BigDecimal("195.50"),
            100,
            Instant.parse("2026-11-09T09:30:00Z")
        ),
        new Trade(
            "T-002",
            "MSFT",
            new BigDecimal("420.25"),
            50,
            Instant.parse("2026-11-09T09:31:00Z")
        )
        ,
        new Trade(
            "T-003",
            "AAPL",
            new BigDecimal("196.210"),
            50,
            Instant.parse("2026-11-09T09:32:00Z")
        )
    );

    public List<Trade> getTrades(String symbol){

        if (symbol == null || symbol.isBlank()){
            return trades;
        }

        return trades.stream()
            .filter(trade ->
                trade.symbol().equalsIgnoreCase(symbol))
            .toList();
    }
}