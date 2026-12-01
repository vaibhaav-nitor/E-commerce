package com.ecommerce.platform.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;

@AutoConfiguration(after = {JacksonAutoConfiguration.class, JdbcTemplateAutoConfiguration.class,
        KafkaAutoConfiguration.class})
@EnableScheduling
public class PlatformMessagingAutoConfiguration {

    @Bean
    EventCodec eventCodec(ObjectMapper objectMapper) {
        return new EventCodec(objectMapper);
    }

    @Bean
    OutboxRepository outboxRepository(JdbcTemplate jdbc) {
        return new OutboxRepository(jdbc);
    }

    @Bean
    DomainEventPublisher domainEventPublisher(OutboxRepository outbox, EventCodec codec,
            @Value("${spring.application.name}") String applicationName) {
        return new DomainEventPublisher(outbox, codec, applicationName);
    }

    @Bean
    @ConditionalOnProperty(name = "platform.outbox.relay-enabled", havingValue = "true", matchIfMissing = true)
    OutboxRelay outboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafkaTemplate) {
        return new OutboxRelay(outbox, kafkaTemplate);
    }

    @Bean
    ProcessedEventStore processedEventStore(JdbcTemplate jdbc) {
        return new ProcessedEventStore(jdbc);
    }

    @Bean
    CommonErrorHandler kafkaCommonErrorHandler(KafkaTemplate<String, String> kafkaTemplate,
            @Value("${platform.kafka.max-retries:3}") int maxRetries,
            @Value("${platform.kafka.retry-initial-interval-ms:500}") long initialIntervalMs) {
        return KafkaErrorHandling.errorHandler(kafkaTemplate, maxRetries, initialIntervalMs);
    }

    @Bean
    KafkaAdmin.NewTopics platformTopics(@Value("${platform.kafka.partitions:3}") int partitions) {
        List<NewTopic> topics = new ArrayList<>();
        for (String name : Topics.ALL) {
            topics.add(TopicBuilder.name(name).partitions(partitions).replicas(1).build());
            topics.add(TopicBuilder.name(name + Topics.DEAD_LETTER_SUFFIX).partitions(partitions).replicas(1)
                    .build());
        }
        return new KafkaAdmin.NewTopics(topics.toArray(NewTopic[]::new));
    }

    @Bean
    MeterBinder outboxMetrics(OutboxRepository outbox) {
        return registry -> Gauge.builder("outbox.pending", outbox, OutboxRepository::countPending)
                .description("Events waiting to be published")
                .register(registry);
    }
}
