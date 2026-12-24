package com.adventurebook.kafka;

import com.adventurebook.AdventureBookApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Adds books over HTTP and plays them, with a real broker as the only place where they are stored. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AddedBooksIT {

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    GamesHealthIndicator gamesHealth;

    @LocalServerPort
    int port;

    @BeforeEach
    void waitUntilReady() {
        waitUntilReady(gamesHealth);
    }

    @Test
    void anAddedBookIsListedAtOnceAndCanBePlayed() throws Exception {
        HttpResponse<String> added = post(port, "/api/books", book("The Added One"));

        assertThat(added.statusCode()).isEqualTo(201);
        assertThat(get(port, "/api/books").body()).contains("The Added One");
        String gameId = startGame(port, idIn(added));
        HttpResponse<String> moved = choose(port, gameId);
        assertThat(moved.body()).contains("\"health\":7", "\"status\":\"WON\"", "Done");
    }

    /** The second backend starts with nothing of its own, like one after a restart. */
    @Test
    void anotherBackendHasTheAddedBooks() throws Exception {
        String early = idIn(post(port, "/api/books", book("Added Before")));

        try (var other = new SpringApplicationBuilder(AdventureBookApplication.class).run(
                "--server.port=0", "--spring.kafka.bootstrap-servers=" + KAFKA.getBootstrapServers())) {
            waitUntilReady(other.getBean(GamesHealthIndicator.class));
            int otherPort = other.getEnvironment().getRequiredProperty("local.server.port", Integer.class);

            assertThat(get(otherPort, "/api/books").body()).contains("Added Before");
            assertThat(choose(otherPort, startGame(otherPort, early)).statusCode()).isEqualTo(200);

            post(port, "/api/books", book("Added After"));
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertThat(get(otherPort, "/api/books").body()).contains("Added After"));
            // Otherwise Kafka waits for it for 10 seconds, and its share of the games gets no answer.
            other.getBean(StreamsBuilderFactoryBean.class).setLeaveGroupOnClose(true);
        }
        waitUntilReady();
    }

    @Test
    void answers503WhileKafkaIsAwayAndARetryAddsTheBookOnce() throws Exception {
        var docker = KAFKA.getDockerClient();

        docker.pauseContainerCmd(KAFKA.getContainerId()).exec();
        try {
            assertThat(post(port, "/api/books", book("Retried")).statusCode()).isEqualTo(503);
        } finally {
            docker.unpauseContainerCmd(KAFKA.getContainerId()).exec();
        }

        // 200 when the first request was stored after all.
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(post(port, "/api/books", book("Retried")).statusCode()).isIn(200, 201));
        assertThat(get(port, "/api/books").body()).containsOnlyOnce("Retried");
    }

    private static void waitUntilReady(GamesHealthIndicator health) {
        await().atMost(Duration.ofSeconds(60)).until(() -> health.health().getStatus().equals(Status.UP));
    }

    private static String book(String title) {
        return """
                {
                  "title": "%s", "author": "Author", "difficulty": "EASY",
                  "sections": [
                    { "id": 1, "text": "Start", "type": "BEGIN", "options": [
                      { "description": "Go", "gotoId": 2,
                        "consequence": { "type": "LOSE_HEALTH", "value": 3, "text": "Ouch" } }
                    ] },
                    { "id": 2, "text": "Done", "type": "END" }
                  ]
                }
                """.formatted(title);
    }

    private static String idIn(HttpResponse<String> response) {
        var id = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(response.body());
        assertThat(id.find()).as(response.body()).isTrue();
        return id.group(1);
    }

    private static String startGame(int port, String bookId) throws Exception {
        String gameId = UUID.randomUUID().toString();
        String body = "{ \"commandId\": \"%s\", \"bookId\": \"%s\" }".formatted(gameId, bookId);
        assertThat(post(port, "/api/games", body).statusCode()).isEqualTo(201);
        return gameId;
    }

    private static HttpResponse<String> choose(int port, String gameId) throws Exception {
        return post(port, "/api/games/" + gameId + "/choices",
                "{ \"commandId\": \"%s\", \"moveNumber\": 0, \"optionIndex\": 0 }".formatted(UUID.randomUUID()));
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        return send(request(port, path));
    }

    private static HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send(request(port, path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private static HttpRequest.Builder request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
