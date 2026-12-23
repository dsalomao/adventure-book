package com.adventurebook.kafka;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Starts games over HTTP, with every command and reply going through a real broker. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class StartGameIT {

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    GamesHealthIndicator gamesHealth;

    @LocalServerPort
    int port;

    @BeforeEach
    void waitUntilGamesAreReady() {
        await().atMost(Duration.ofSeconds(60))
                .until(() -> gamesHealth.health().getStatus().equals(Status.UP));
    }

    @Test
    void aRetryWithTheSameCommandIdStartsOneGame() throws Exception {
        String commandId = UUID.randomUUID().toString();

        HttpResponse<String> first = startGame(commandId, "the-lamp-at-gull-rock");
        HttpResponse<String> retry = startGame(commandId, "the-lamp-at-gull-rock");

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(first.body()).contains("\"id\":\"" + commandId + "\"", "\"health\":10");
        assertThat(retry.statusCode()).isEqualTo(201);
        assertThat(retry.body()).isEqualTo(first.body());
        assertThat(committedRecords(Topics.GAME_EVENTS, commandId)).hasSize(1);
    }

    @Test
    void anUnreadableCommandGoesToTheDeadLetterTopicAndTheNextOneStillWorks() throws Exception {
        String commandId = UUID.randomUUID().toString();
        // The same key puts both commands in the same partition, one behind the other.
        try (var producer = new KafkaProducer<>(
                Map.<String, Object>of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()),
                new StringSerializer(), new StringSerializer())) {
            producer.send(new ProducerRecord<>(Topics.GAME_COMMANDS, commandId, "not a command")).get();
        }

        assertThat(startGame(commandId, "the-lamp-at-gull-rock").statusCode()).isEqualTo(201);
        assertThat(committedRecords(Topics.GAME_COMMANDS_DLQ, commandId))
                .extracting(ConsumerRecord::value)
                .containsExactly("not a command");
    }

    @Test
    void answers503WhileKafkaIsAwayAndARetryStartsTheGameOnce() throws Exception {
        String commandId = UUID.randomUUID().toString();
        var docker = KAFKA.getDockerClient();

        docker.pauseContainerCmd(KAFKA.getContainerId()).exec();
        try {
            assertThat(startGame(commandId, "the-lamp-at-gull-rock").statusCode()).isEqualTo(503);
        } finally {
            docker.unpauseContainerCmd(KAFKA.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(startGame(commandId, "the-lamp-at-gull-rock").statusCode()).isEqualTo(201));
        assertThat(committedRecords(Topics.GAME_EVENTS, commandId)).hasSize(1);
    }

    private HttpResponse<String> startGame(String commandId, String bookId) throws Exception {
        String body = "{ \"commandId\": \"%s\", \"bookId\": \"%s\" }".formatted(commandId, bookId);
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/games"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    /** Reads a topic from its start to its current end. */
    private static List<ConsumerRecord<String, String>> committedRecords(String topic, String key) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            List<TopicPartition> partitions = consumer.partitionsFor(topic).stream()
                    .map(partition -> new TopicPartition(topic, partition.partition()))
                    .toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
            List<ConsumerRecord<String, String>> found = new ArrayList<>();
            while (partitions.stream().anyMatch(partition -> consumer.position(partition) < ends.get(partition))) {
                consumer.poll(Duration.ofMillis(200)).forEach(record -> {
                    if (key.equals(record.key())) {
                        found.add(record);
                    }
                });
            }
            return found;
        }
    }
}
