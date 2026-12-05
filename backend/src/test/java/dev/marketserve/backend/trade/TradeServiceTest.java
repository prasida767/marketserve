package dev.marketserve.backend.trade;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;


public class TradeServiceTest {

    private final TradeService tradeService = new TradeService();

    @Test
    void shouldReturnAllTradesWhenSymbolIsNull(){
        List<Trade> trades = tradeService.getTrades(null);

        assertEquals(3, trades.size());
    }

    @Test 
    void shoudlFilterTradesBySymbol() {
        List<Trade> trades = tradeService.getTrades("AAPL");

        assertEquals(2, trades.size());

        assertTrue(
            trades.stream().allMatch(trade -> trade.symbol().equals("AAPL"))
        );
    }

    @Test 
    void shouldReturnEmptyListForUnknownSymbol() {
        List<Trade> trades = tradeService.getTrades("GOOG");

        assertTrue(trades.isEmpty());
    }
    
}
