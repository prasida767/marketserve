package dev.marketserve.backend.liquidity;

import java.math.BigDecimal;
import java.time.LocalDate;

record LiquiditySummary(String currency, LocalDate settlementDate, BigDecimal openingCash,
                        BigDecimal inflows, BigDecimal outflows, BigDecimal netCashFlow,
                        BigDecimal projectedClosingCash, BigDecimal fundingShortfall) {
}
