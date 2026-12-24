package com.adventurebook.kafka;

import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.apache.kafka.streams.state.HostInfo;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/** Asks another backend for a value from its part of a store. {@link StoreController} answers. */
@Component
class OtherBackends {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    /** @throws InvalidStateStoreException when the other backend does not know, or does not answer */
    <V> Optional<V> find(HostInfo backend, String storeName, String key, Class<V> type) {
        // Someone can try to log in with any name, so the key can hold any character.
        URI uri = URI.create("http://%s:%d%s/%s?key=%s".formatted(backend.host(), backend.port(),
                StoreController.PATH, storeName, URLEncoder.encode(key, StandardCharsets.UTF_8)));
        try {
            HttpResponse<byte[]> response = http.send(
                    HttpRequest.newBuilder(uri).timeout(TIMEOUT).build(), HttpResponse.BodyHandlers.ofByteArray());
            return switch (response.statusCode()) {
                case 200 -> Optional.of(JsonSerdes.of(type).deserializer().deserialize(storeName, response.body()));
                case 204 -> Optional.empty();
                default -> throw new InvalidStateStoreException(
                        "Backend " + backend + " answered " + response.statusCode() + " for " + storeName);
            };
        } catch (IOException e) {
            throw new InvalidStateStoreException("Backend " + backend + " did not answer", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InvalidStateStoreException("Interrupted while asking backend " + backend, e);
        }
    }
}
