package dev.marketserve.backend.liquidity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LiquidityServiceTest {

    @Test
    void shouldDeduplicateAndUseExactDecimalArithmetic() {
        LocalDate date = LocalDate.of(2026, 1, 7);
        SettlementCashFlow debit = new SettlementCashFlow("CF-1", null, "GBP", new BigDecimal("0.30"),
                SettlementCashFlow.Direction.OUTFLOW, date, Instant.EPOCH, SettlementCashFlow.Status.EXPECTED);
        SettlementCashFlow settled = new SettlementCashFlow("CF-2", null, "GBP", new BigDecimal("4.55"),
                SettlementCashFlow.Direction.OUTFLOW, date, Instant.EPOCH, SettlementCashFlow.Status.SETTLED);

        LiquiditySummary result = LiquidityService.summarize("GBP", date, new BigDecimal("0.10"),
                List.of(debit, debit, settled));

        assertEquals(new BigDecimal("0.30"), result.outflows());
        assertEquals(new BigDecimal("-0.20"), result.projectedClosingCash());
        assertEquals(new BigDecimal("0.20"), result.fundingShortfall());
        assertThrows(IllegalArgumentException.class, () -> new SettlementCashFlow(
                "CF-3", null, "XYZ", BigDecimal.ONE, SettlementCashFlow.Direction.OUTFLOW,
                date, Instant.EPOCH, SettlementCashFlow.Status.EXPECTED));
    }
}
