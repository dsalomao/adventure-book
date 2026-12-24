package com.adventurebook.kafka;

import com.adventurebook.AdventureBookApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.health.contributor.Status;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.test.util.TestSocketUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Two backends share the games, and each must answer for all of them. */
@Testcontainers
class SeveralBackendsIT {

    /** Enough that both backends have some of them. */
    private static final int GAMES = 20;

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    private static final List<Integer> PORTS = new ArrayList<>();
    private static final List<ConfigurableApplicationContext> BACKENDS = new ArrayList<>();

    @BeforeAll
    static void startBackends() {
        for (int i = 0; i < 2; i++) {
            int port = TestSocketUtils.findAvailableTcpPort();
            PORTS.add(port);
            BACKENDS.add(new SpringApplicationBuilder(AdventureBookApplication.class).run(
                    "--server.port=" + port,
                    "--spring.kafka.bootstrap-servers=" + KAFKA.getBootstrapServers(),
                    "--spring.kafka.streams.properties.application.server=localhost:" + port));
        }
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(BACKENDS).allSatisfy(backend -> {
            assertThat(backend.getBean(GamesHealthIndicator.class).health().getStatus()).isEqualTo(Status.UP);
            assertThat(backend.getBean(StreamsBuilderFactoryBean.class).getKafkaStreams().metadataForAllStreamsClients())
                    .hasSize(2).allSatisfy(client -> assertThat(client.stateStoreNames())
                            .contains(GameTopology.GAMES_STORE));
        }));
    }

    @AfterAll
    static void stopBackends() {
        BACKENDS.forEach(ConfigurableApplicationContext::close);
    }

    @Test
    void eachBackendReadsEveryGame() throws Exception {
        try (HttpClient guest = HttpClient.newHttpClient()) {
            for (int i = 0; i < GAMES; i++) {
                String gameId = UUID.randomUUID().toString();
                startGame(guest, PORTS.get(i % 2), gameId);
                String afterChoice = post(guest, PORTS.get((i + 1) % 2), "/api/games/" + gameId + "/choices",
                        "{ \"commandId\": \"%s\", \"moveNumber\": 0, \"optionIndex\": 1 }"
                                .formatted(UUID.randomUUID())).body();

                for (int port : PORTS) {
                    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                            assertThat(get(guest, port, "/api/games/" + gameId).body()).isEqualTo(afterChoice));
                }
            }
            for (int port : PORTS) {
                assertThat(get(guest, port, "/api/games/" + UUID.randomUUID()).statusCode()).isEqualTo(404);
            }
        }
    }

    /** The account and the list of games are each kept by one of the two, and often not by the same one. */
    @Test
    void aPlayerLogsInAndFindsTheirGamesOnEachBackend() throws Exception {
        for (int i = 0; i < 6; i++) {
            String credentials = "{ \"name\": \"ines-%d\", \"password\": \"gull rock at night\" }".formatted(i);
            String gameId = UUID.randomUUID().toString();
            try (HttpClient browser = browser()) {
                assertThat(post(browser, PORTS.get(0), "/api/players", credentials).statusCode()).isEqualTo(201);
                startGame(browser, PORTS.get(0), gameId);
            }
            for (int port : PORTS) {
                try (HttpClient browser = browser()) {
                    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                            assertThat(post(browser, port, "/api/login", credentials).statusCode()).isEqualTo(200));
                    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                            assertThat(get(browser, port, "/api/games").body()).contains(gameId));
                }
            }
        }
    }

    @Test
    void aLoginCountsOnEachBackendUntilThePlayerLogsOutOnOneOfThem() throws Exception {
        try (HttpClient browser = browser()) {
            HttpResponse<String> created = post(browser, PORTS.get(0), "/api/players",
                    "{ \"name\": \"maren\", \"password\": \"gull rock at night\" }");
            // The other backend gets to know the login a moment after the one that answered.
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertThat(get(browser, PORTS.get(1), "/api/player").body()).contains("maren"));
            String cookie = created.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];

            assertThat(post(browser, PORTS.get(1), "/api/logout", "").statusCode()).isEqualTo(204);

            // Someone who kept the cookie is logged out too.
            try (HttpClient other = HttpClient.newHttpClient()) {
                await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                    for (int port : PORTS) {
                        assertThat(other.send(request(port, "/api/player").header("Cookie", cookie).build(),
                                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(204);
                    }
                });
            }
        }
    }

    @Test
    void anUnknownNameWithStrangeCharactersIsAWrongLoginOnEachBackend() throws Exception {
        try (HttpClient guest = HttpClient.newHttpClient()) {
            for (String name : List.of("a/b?key=c&d", "../é %", "e", "f", "g")) {
                for (int port : PORTS) {
                    assertThat(post(guest, port, "/api/login",
                            "{ \"name\": \"%s\", \"password\": \"gull rock at night\" }".formatted(name))
                            .statusCode()).isEqualTo(401);
                }
            }
        }
    }

    private static void startGame(HttpClient client, int port, String gameId) throws Exception {
        assertThat(post(client, port, "/api/games",
                "{ \"commandId\": \"%s\", \"bookId\": \"the-lamp-at-gull-rock\" }".formatted(gameId)).statusCode())
                .isEqualTo(201);
    }

    /** Keeps its cookies, and so its login. */
    private static HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    private static HttpResponse<String> get(HttpClient client, int port, String path) throws Exception {
        return client.send(request(port, path).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(HttpClient client, int port, String path, String body) throws Exception {
        return client.send(request(port, path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest.Builder request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }
}
