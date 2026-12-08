package dev.marketserve.backend.liquidity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

record SettlementCashFlow(String id, String tradeId, String currency, BigDecimal amount,
                          Direction direction, LocalDate settlementDate, Instant eventTime, Status status) {
    enum Direction { INFLOW, OUTFLOW }
    enum Status { EXPECTED, SETTLED }

    SettlementCashFlow {
        if (id == null || id.isBlank() || !("GBP".equals(currency) || "USD".equals(currency))
                || amount == null || amount.signum() <= 0 || amount.scale() > 2
                || direction == null || settlementDate == null || eventTime == null || status == null) {
            throw new IllegalArgumentException("Invalid settlement cash flow");
        }
    }
}
