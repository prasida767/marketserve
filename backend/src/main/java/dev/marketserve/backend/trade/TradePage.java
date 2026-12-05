package dev.marketserve.backend.trade;

import java.util.List;

public record TradePage(
    List<Trade> trades,
    String nextCursor
) {
    
}
