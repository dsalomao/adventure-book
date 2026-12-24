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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.util.FileSystemUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Plays games over HTTP, with every command and reply going through a real broker. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class GameCommandsIT {

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    GamesHealthIndicator gamesHealth;

    @Autowired
    StreamsBuilderFactoryBean streams;

    @Value("${spring.kafka.streams.state-dir}")
    String stateDir;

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
    void playsABookToItsEndAndCountsEachChoiceOnce() throws Exception {
        String gameId = UUID.randomUUID().toString();
        startGame(gameId, "the-lamp-at-gull-rock");
        int[] winningPath = {1, 1, 0, 1};

        for (int move = 0; move < winningPath.length; move++) {
            String choice = choiceBody(move, winningPath[move]);
            HttpResponse<String> first = choose(gameId, choice);
            assertThat(first.statusCode()).isEqualTo(200);
            assertThat(first.body()).contains("\"moveNumber\":" + (move + 1));

            // The same command again is a retry. Another command for the same move is a double click.
            assertThat(choose(gameId, choice).body()).isEqualTo(first.body());
            assertThat(choose(gameId, choiceBody(move, winningPath[move])).statusCode()).isEqualTo(409);

            boolean last = move == winningPath.length - 1;
            assertThat(first.body()).contains(last ? "\"status\":\"WON\"" : "\"status\":\"IN_PROGRESS\"");
        }
        assertThat(committedRecords(Topics.GAME_EVENTS, gameId)).hasSize(1 + winningPath.length);
    }

    @Test
    void aSavedGameIsReadBackAsItWasAfterTheLastChoice() throws Exception {
        String gameId = UUID.randomUUID().toString();
        assertThat(read(gameId).statusCode()).isEqualTo(404);
        startGame(gameId, "the-lamp-at-gull-rock");
        String afterChoice = choose(gameId, choiceBody(0, 1)).body();

        // Nothing promises that the store shows a commit as early as the reply to it arrives.
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(read(gameId).body()).isEqualTo(afterChoice));
    }

    /** A new backend has no local copy of the games, so it can only have them from Kafka. */
    @Test
    void aSavedGameSurvivesTheLossOfTheLocalStore() throws Exception {
        String gameId = UUID.randomUUID().toString();
        startGame(gameId, "the-lamp-at-gull-rock");
        String afterChoice = choose(gameId, choiceBody(0, 1)).body();
        String credentials = credentials("nadia-" + UUID.randomUUID().toString().substring(0, 8));
        String playersGameId = UUID.randomUUID().toString();
        try (HttpClient loggedIn = browser()) {
            post(loggedIn, "/api/players", credentials);
            startGame(loggedIn, playersGameId, "the-lamp-at-gull-rock");
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertThat(get(loggedIn, "/api/games").body()).contains(playersGameId));

            loseTheLocalStore(gameId, credentials);

            // The login has survived as well.
            assertThat(get(loggedIn, "/api/games").body()).contains(playersGameId);
        }
        assertThat(read(gameId).body()).isEqualTo(afterChoice);
        try (HttpClient browser = browser()) {
            assertThat(post(browser, "/api/login", credentials).statusCode()).isEqualTo(200);
            assertThat(get(browser, "/api/games").body()).contains(playersGameId);
        }
        assertThat(choose(gameId, choiceBody(1, 1)).statusCode()).isEqualTo(200);
    }

    private void loseTheLocalStore(String gameId, String credentials) throws Exception {
        streams.stop();
        try {
            assertThat(read(gameId).statusCode()).isEqualTo(503);
            assertThat(post("/api/login", credentials).statusCode()).isEqualTo(503);
            FileSystemUtils.deleteRecursively(Path.of(stateDir));
        } finally {
            streams.start();
        }
        waitUntilGamesAreReady();
    }

    @Test
    void aPlayerFindsTheGameInAnotherBrowserAndNobodyElseCanPlayIt() throws Exception {
        String credentials = credentials("ines-" + UUID.randomUUID().toString().substring(0, 8));
        String gameId = UUID.randomUUID().toString();
        try (HttpClient browser = browser(); HttpClient otherBrowser = browser(); HttpClient guest = browser()) {
            assertThat(post(browser, "/api/players", credentials).statusCode()).isEqualTo(201);
            startGame(browser, gameId, "the-lamp-at-gull-rock");
            HttpResponse<String> afterChoice =
                    post(browser, "/api/games/" + gameId + "/choices", choiceBody(0, 1));
            assertThat(afterChoice.body()).contains("\"guest\":false");

            HttpResponse<String> login = post(otherBrowser, "/api/login", credentials);
            assertThat(login.statusCode()).isEqualTo(200);
            assertThat(login.headers().firstValue("Set-Cookie").orElseThrow())
                    .contains("HttpOnly", "SameSite=Strict");
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertThat(get(otherBrowser, "/api/games").body())
                            .isEqualTo("{\"the-lamp-at-gull-rock\":\"" + gameId + "\"}"));
            assertThat(get(otherBrowser, "/api/games/" + gameId).body()).isEqualTo(afterChoice.body());

            assertThat(get(guest, "/api/games/" + gameId).statusCode()).isEqualTo(403);
            assertThat(post(guest, "/api/games/" + gameId + "/choices", choiceBody(1, 1)).statusCode())
                    .isEqualTo(403);
        }
        assertThat(committedRecords(Topics.GAME_EVENTS, gameId)).hasSize(2)
                .allSatisfy(event -> assertThat(event.value()).containsPattern("\"playerId\":\"[0-9a-f-]{36}\""));
    }

    @Test
    void aGuestsGameMovesToTheAccountWhenItIsSaved() throws Exception {
        String gameId = UUID.randomUUID().toString();
        startGame(gameId, "the-lamp-at-gull-rock");
        String afterChoice = choose(gameId, choiceBody(0, 1)).body();

        try (HttpClient browser = browser()) {
            post(browser, "/api/players", credentials("tomas-" + UUID.randomUUID().toString().substring(0, 8)));
            HttpResponse<String> saved = post(browser, "/api/games/" + gameId + "/save",
                    "{ \"commandId\": \"" + UUID.randomUUID() + "\" }");

            assertThat(saved.body()).isEqualTo(afterChoice.replace("\"guest\":true", "\"guest\":false"));
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertThat(get(browser, "/api/games").body()).contains(gameId));
        }
        assertThat(read(gameId).statusCode()).isEqualTo(403);
    }

    /** Both requests are on their way before either is answered, so only the order in Kafka decides. */
    @Test
    void twoPlayersWhoAskForTheSameNameAtOnceDoNotBothGetIt() throws Exception {
        String name = "race-" + UUID.randomUUID().toString().substring(0, 8);
        try (HttpClient first = browser(); HttpClient second = browser()) {
            var answers = List.of(
                    first.sendAsync(postRequest("/api/players", credentials(name)),
                            HttpResponse.BodyHandlers.ofString()),
                    second.sendAsync(postRequest("/api/players", credentials(name).replace("gull", "seal")),
                            HttpResponse.BodyHandlers.ofString()));

            assertThat(answers).extracting(answer -> answer.get().statusCode())
                    .containsExactlyInAnyOrder(201, 409);
        }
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
        try (HttpClient client = HttpClient.newHttpClient()) {
            return startGame(client, commandId, bookId);
        }
    }

    private HttpResponse<String> startGame(HttpClient client, String commandId, String bookId) throws Exception {
        String body = "{ \"commandId\": \"%s\", \"bookId\": \"%s\" }".formatted(commandId, bookId);
        return post(client, "/api/games", body);
    }

    private HttpResponse<String> choose(String gameId, String body) throws Exception {
        return post("/api/games/" + gameId + "/choices", body);
    }

    private static String choiceBody(int moveNumber, int optionIndex) {
        return "{ \"commandId\": \"%s\", \"moveNumber\": %d, \"optionIndex\": %d }"
                .formatted(UUID.randomUUID(), moveNumber, optionIndex);
    }

    private HttpResponse<String> read(String gameId) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return get(client, "/api/games/" + gameId);
        }
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return post(client, path, body);
        }
    }

    /** Keeps its cookies, and so its login. */
    private static HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    private static String credentials(String name) {
        return "{ \"name\": \"%s\", \"password\": \"gull rock at night\" }".formatted(name);
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(HttpClient client, String path, String body) throws Exception {
        return client.send(postRequest(path, body), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest postRequest(String path, String body) {
        return request(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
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
