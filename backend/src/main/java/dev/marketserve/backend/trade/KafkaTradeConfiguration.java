package dev.marketserve.backend.trade;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.CommonContainerStoppingErrorHandler;
import org.springframework.kafka.listener.CommonErrorHandler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "marketserve.kafka.enabled", havingValue = "true")
class KafkaTradeConfiguration {

    @Bean
    NewTopic tradesTopic(@Value("${marketserve.kafka.topic}") String topic) {
        return TopicBuilder.name(topic).partitions(3).replicas(1).build();
    }

    @Bean
    CommonErrorHandler tradeConsumerErrorHandler() {
        return new CommonContainerStoppingErrorHandler();
    }
}
