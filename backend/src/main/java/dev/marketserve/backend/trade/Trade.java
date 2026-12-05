package dev.marketserve.backend.trade;

import java.math.BigDecimal;
import java.time.Instant;

public record Trade(
    String tradeId,
    String symbol,
    BigDecimal price,
    long quantity,
    Instant timestamp
){
    
}