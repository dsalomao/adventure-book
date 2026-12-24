package com.adventurebook.simulation;

import com.adventurebook.simulation.SimulationController.BackendShare;
import com.adventurebook.simulation.SimulationController.Update;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Runs the simulation against a real broker, the way its page does. */
@Testcontainers
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = OnlyInSimulation.SETTING + "=true")
class SimulationIT {

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    JsonMapper json;

    @Autowired
    Producers producers;

    @LocalServerPort
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void playsAsManyUsersAndShowsTheEventsUntilThePageIsClosed() throws Exception {
        await().atMost(Duration.ofSeconds(60)).until(() -> get("/api/health").statusCode() == 200);
        assertThat(get("/api/simulation").body()).isEqualTo("{\"enabled\":true}");
        assertThat(setVolume("5001")).isEqualTo(400);
        assertThat(setVolume("null")).isEqualTo(400);

        HttpResponse<Stream<String>> page =
                client.send(request("/api/simulation/updates").build(), HttpResponse.BodyHandlers.ofLines());
        try (Stream<String> lines = page.body()) {
            Iterator<Update> updates = lines.filter(line -> line.startsWith("data:"))
                    .map(line -> json.readValue(line.substring("data:".length()), Update.class))
                    .iterator();
            assertThat(setVolume("60")).isEqualTo(204);

            Update busy = next(updates, update -> update.eventsPerSecond() >= 40);
            assertThat(busy.askedPerSecond()).isEqualTo(60);
            assertThat(busy.users()).isBetween(20, 60);
            assertThat(busy.interval().medianMillis()).isPositive();
            assertThat(busy.interval().shown()).hasSizeBetween(1, Measurements.MAX_SHOWN)
                    .allSatisfy(happening -> assertThat(happening.user()).matches("User \\d+"));
            next(updates, update -> update.interval().gamesFinished() > 0);
            // The only backend has all partitions, and so all events.
            Update shared = next(updates, update -> !update.backends().isEmpty() && update.eventsPerSecond() > 0);
            assertThat(shared.backends()).containsExactly(new BackendShare(1, 3, shared.eventsPerSecond()));

            assertThat(setVolume("0")).isEqualTo(204);
            Update quiet = next(updates, update -> update.waiting() == 0 && update.interval().events() == 0);
            assertThat(quiet.askedPerSecond()).isZero();
            assertThat(setVolume("60")).isEqualTo(204);
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> producers.rate() == 0);
    }

    private static Update next(Iterator<Update> updates, Predicate<Update> condition) {
        // One minute of updates.
        for (int i = 0; i < 120; i++) {
            Update update = updates.next();
            if (condition.test(update)) {
                return update;
            }
        }
        throw new AssertionError("No such update within a minute");
    }

    private int setVolume(String perSecond) throws Exception {
        return client.send(request("/api/simulation/volume")
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{ \"perSecond\": %s }".formatted(perSecond)))
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }
}
