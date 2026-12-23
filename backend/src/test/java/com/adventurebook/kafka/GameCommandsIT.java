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

        streams.stop();
        try {
            assertThat(read(gameId).statusCode()).isEqualTo(503);
            FileSystemUtils.deleteRecursively(Path.of(stateDir));
        } finally {
            streams.start();
        }
        waitUntilGamesAreReady();

        assertThat(read(gameId).body()).isEqualTo(afterChoice);
        assertThat(choose(gameId, choiceBody(1, 1)).statusCode()).isEqualTo(200);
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
        return post("/api/games", body);
    }

    private HttpResponse<String> choose(String gameId, String body) throws Exception {
        return post("/api/games/" + gameId + "/choices", body);
    }

    private static String choiceBody(int moveNumber, int optionIndex) {
        return "{ \"commandId\": \"%s\", \"moveNumber\": %d, \"optionIndex\": %d }"
                .formatted(UUID.randomUUID(), moveNumber, optionIndex);
    }

    private HttpResponse<String> read(String gameId) throws Exception {
        return send(request("/api/games/" + gameId));
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return send(request(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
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
