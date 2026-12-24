package com.adventurebook.kafka;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaAdmin;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Starts the application against a real broker, in the version Docker Compose uses. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class KafkaSetupIT {

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    KafkaAdmin kafkaAdmin;

    @LocalServerPort
    int port;

    @Test
    void createsTheTopics() {
        var topics = kafkaAdmin.describeTopics(Topics.GAME_COMMANDS, Topics.GAME_EVENTS,
                Topics.GAME_REPLIES, Topics.GAME_COMMANDS_DLQ,
                Topics.ACCOUNT_COMMANDS, Topics.ACCOUNT_REPLIES, Topics.LOGINS, Topics.BOOKS);

        assertThat(topics).hasSize(8);
        assertThat(topics.get(Topics.GAME_EVENTS).partitions()).hasSize(3);
    }

    @Test
    void neverDeletesGameEvents() throws Exception {
        Config config = configOf(Topics.GAME_EVENTS);

        assertThat(config.get(TopicConfig.CLEANUP_POLICY_CONFIG).value()).isEqualTo("delete");
        assertThat(config.get(TopicConfig.RETENTION_MS_CONFIG).value()).isEqualTo("-1");
        assertThat(config.get(TopicConfig.RETENTION_BYTES_CONFIG).value()).isEqualTo("-1");
    }

    @Test
    void keepsTheLatestVersionOfEachBook() throws Exception {
        assertThat(configOf(Topics.BOOKS).get(TopicConfig.CLEANUP_POLICY_CONFIG).value())
                .isEqualTo("compact");
    }

    /** Health is down until the games are loaded, which takes a few seconds after the start. */
    @Test
    void reportsKafkaAndTheGamesInTheHealthCheck() {
        try (HttpClient client = HttpClient.newHttpClient()) {
            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/health")).build(),
                        HttpResponse.BodyHandlers.ofString());

                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.body()).contains(
                        "\"kafka\":{\"status\":\"UP\"}", "\"games\":{\"status\":\"UP\"}");
            });
        }
    }

    @Test
    void hasNoSimulationUnlessItIsTurnedOn() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            var status = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/simulation")).build();
            var updates = HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/api/simulation/updates")).build();

            assertThat(client.send(status, HttpResponse.BodyHandlers.ofString()).body())
                    .isEqualTo("{\"enabled\":false}");
            assertThat(client.send(updates, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
        }
    }

    private Config configOf(String topic) throws Exception {
        var resource = new ConfigResource(ConfigResource.Type.TOPIC, topic);
        try (Admin admin = Admin.create(kafkaAdmin.getConfigurationProperties())) {
            return admin.describeConfigs(List.of(resource)).all().get().get(resource);
        }
    }
}
