package dev.marketserve.backend.trade;

import java.math.BigDecimal;
import java.util.List;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KafkaTradeConsumerTest {

    private static final String EVENT = """
            {"tradeId":"LIVE-1","symbol":"AAPL","price":"195.50","quantity":10,
             "timestamp":"2026-01-05T09:30:00Z"}
            """;

    @Test
    void shouldAcceptAValidTradeOnceAndRejectBadRecords() {
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        LiveTradeStore store = new LiveTradeStore();
        KafkaTradeConsumer consumer = new KafkaTradeConsumer(JsonMapper.builder().build(), store, metrics);
        consumer.consumeTrade(record(0, "AAPL", "{broken"));
        consumer.consumeTrade(record(1, "MSFT", EVENT));
        consumer.consumeTrade(record(2, "AAPL", EVENT.replace("195.50", "-2.00")));
        consumer.consumeTrade(record(3, "AAPL", null));
        consumer.consumeTrade(record(4, "AAPL", EVENT));
        consumer.consumeTrade(record(5, "AAPL", EVENT));
        consumer.consumeTrade(record(6, "AAPL", EVENT.replace("\"quantity\":10", "\"quantity\":1.5")));

        List<Trade> trades = store.recent("aapl", 10);
        assertEquals(1, trades.size());
        assertEquals(new BigDecimal("195.50"), trades.getFirst().price());
        assertEquals(1.0, metrics.get("marketserve.live.trades").tag("outcome", "accepted").counter().count());
        assertEquals(1.0, metrics.get("marketserve.live.trades").tag("outcome", "duplicate").counter().count());
        assertEquals(5.0, metrics.get("marketserve.live.trades").tag("outcome", "rejected").counter().count());
    }

    private ConsumerRecord<String, String> record(long offset, String key, String value) {
        return new ConsumerRecord<>("test.trades", 0, offset, key, value);
    }
}
