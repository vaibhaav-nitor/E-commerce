package com.ecommerce.platform.testing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Predicate;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

/** Plays the role of "the other service" in integration tests. */
public final class KafkaTestClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private KafkaTestClient() {
    }

    public static String envelope(UUID eventId, String eventType, Object payload) {
        try {
            return MAPPER.writeValueAsString(Map.of(
                    "eventId", eventId.toString(),
                    "eventType", eventType,
                    "eventVersion", "1.0",
                    "source", "integration-test",
                    "timestamp", Instant.now().toString(),
                    "correlationId", UUID.randomUUID().toString(),
                    "payload", payload));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static void send(String topic, String key, String value) {
        Map<String, Object> config = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, IntegrationContainers.KAFKA.getBootstrapServers());
        try (KafkaProducer<String, String> producer =
                new KafkaProducer<>(config, new StringSerializer(), new StringSerializer())) {
            producer.send(new ProducerRecord<>(topic, key, value)).get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Reads the whole topic and returns the raw values that match. */
    public static List<String> readAll(String topic, Predicate<String> filter) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, IntegrationContainers.KAFKA.getBootstrapServers(),
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        try (KafkaConsumer<String, String> consumer =
                new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            List<PartitionInfo> partitions = consumer.partitionsFor(topic);
            List<TopicPartition> assignment = partitions.stream()
                    .map(p -> new TopicPartition(topic, p.partition()))
                    .toList();
            consumer.assign(assignment);
            consumer.seekToBeginning(assignment);
            Map<TopicPartition, Long> end = consumer.endOffsets(assignment);
            List<String> matches = new ArrayList<>();
            while (assignment.stream().anyMatch(p -> consumer.position(p) < end.get(p))) {
                consumer.poll(Duration.ofMillis(200)).forEach(r -> {
                    if (filter.test(r.value())) {
                        matches.add(r.value());
                    }
                });
            }
            return matches;
        }
    }

    /** Events of a type whose payload field equals the value. */
    public static List<JsonNode> events(String topic, String eventType, String payloadField, String value) {
        return readAll(topic, raw -> true).stream()
                .map(KafkaTestClient::tryParse)
                .filter(node -> node != null && eventType.equals(node.path("eventType").asText())
                        && value.equals(node.path("payload").path(payloadField).asText()))
                .toList();
    }

    private static JsonNode tryParse(String raw) {
        try {
            return MAPPER.readTree(raw);
        } catch (JsonProcessingException notJson) {
            return null;
        }
    }
}
