package dev.marketserve.backend.trade;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

@Component
public class KafkaTradeConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaTradeConsumer.class);

    private final ObjectReader reader;
    private final LiveTradeStore store;
    private final Counter accepted;
    private final Counter duplicate;
    private final Counter rejected;

    KafkaTradeConsumer(ObjectMapper mapper, LiveTradeStore store, MeterRegistry metrics) {
        this.reader = mapper.readerFor(Trade.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        this.store = store;
        this.accepted = metrics.counter("marketserve.live.trades", "outcome", "accepted");
        this.duplicate = metrics.counter("marketserve.live.trades", "outcome", "duplicate");
        this.rejected = metrics.counter("marketserve.live.trades", "outcome", "rejected");
    }

    @KafkaListener(topics = "${marketserve.kafka.topic}")
    public void consumeTrade(ConsumerRecord<String, String> record) {
        Trade trade;
        try {
            trade = record.value() == null ? null : reader.readValue(record.value());
        } catch (JacksonException e) {
            reject(record, "invalid_json");
            return;
        }

        if (!valid(trade, record.key())) {
            reject(record, "invalid_trade_or_key");
            return;
        }

        if (store.add(trade)) {
            accepted.increment();
        } else {
            duplicate.increment();
        }
    }

    private boolean valid(Trade trade, String key) {
        return trade != null && trade.tradeId() != null
                && trade.tradeId().matches("[A-Za-z0-9_=-]{1,100}")
                && trade.symbol() != null && trade.symbol().matches("[A-Z0-9][A-Z0-9.-]{0,31}")
                && trade.symbol().equals(key)
                && trade.price() != null && trade.price().signum() > 0
                && trade.price().precision() <= 18 && trade.price().scale() >= 0 && trade.price().scale() <= 8
                && trade.quantity() > 0 && trade.timestamp() != null;
    }

    private void reject(ConsumerRecord<String, String> record, String reason) {
        rejected.increment();
        log.atWarn().addKeyValue("topic", record.topic()).addKeyValue("partition", record.partition())
                .addKeyValue("offset", record.offset()).addKeyValue("reason", reason)
                .log("Rejected trade event");
    }
}
