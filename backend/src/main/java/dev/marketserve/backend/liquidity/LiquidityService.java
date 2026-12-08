package dev.marketserve.backend.liquidity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class LiquidityService {

    private static final LocalDate DEMO_DATE = LocalDate.of(2026, 1, 7);
    private static final Instant DEMO_EVENT_TIME = Instant.parse("2026-01-05T10:00:00Z");
    private static final List<SettlementCashFlow> DEMO_FLOWS = List.of(
            flow("CF-001", "SIM-SELL-001", "GBP", "3000000.00", SettlementCashFlow.Direction.INFLOW),
            flow("CF-002", "SIM-BUY-002", "GBP", "14000000.00", SettlementCashFlow.Direction.OUTFLOW),
            flow("CF-003", "SIM-SELL-003", "USD", "125.45", SettlementCashFlow.Direction.INFLOW));

    private final Map<String, BigDecimal> openingCash;

    LiquidityService(@Value("${marketserve.liquidity.opening-gbp:10000000.00}") BigDecimal gbp,
                     @Value("${marketserve.liquidity.opening-usd:0.00}") BigDecimal usd) {
        if (gbp.signum() < 0 || usd.signum() < 0 || gbp.scale() > 2 || usd.scale() > 2) {
            throw new IllegalArgumentException("Opening cash must be nonnegative with at most two decimal places");
        }
        openingCash = Map.of("GBP", gbp, "USD", usd);
    }

    List<LiquiditySummary> summaries(LocalDate date) {
        return openingCash.keySet().stream().sorted()
                .map(currency -> summarize(currency, date, openingCash.get(currency), DEMO_FLOWS))
                .toList();
    }

    static LiquiditySummary summarize(String currency, LocalDate date, BigDecimal opening,
                                      List<SettlementCashFlow> flows) {
        BigDecimal inflows = BigDecimal.ZERO;
        BigDecimal outflows = BigDecimal.ZERO;
        Set<String> seen = new HashSet<>();
        for (SettlementCashFlow flow : flows) {
            if (!flow.currency().equals(currency) || !flow.settlementDate().equals(date)
                    || flow.status() != SettlementCashFlow.Status.EXPECTED || !seen.add(flow.id())) {
                continue;
            }
            switch (flow.direction()) {
                case INFLOW -> inflows = inflows.add(flow.amount());
                case OUTFLOW -> outflows = outflows.add(flow.amount());
            }
        }
        BigDecimal net = inflows.subtract(outflows);
        BigDecimal closing = opening.add(net);
        return new LiquiditySummary(currency, date, opening, inflows, outflows, net, closing,
                closing.negate().max(BigDecimal.ZERO));
    }

    private static SettlementCashFlow flow(String id, String tradeId, String currency, String amount,
                                           SettlementCashFlow.Direction direction) {
        return new SettlementCashFlow(id, tradeId, currency, new BigDecimal(amount), direction,
                DEMO_DATE, DEMO_EVENT_TIME, SettlementCashFlow.Status.EXPECTED);
    }
}
