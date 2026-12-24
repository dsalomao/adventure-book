package com.adventurebook.kafka;

import com.adventurebook.player.AccountsUnavailableException;
import com.adventurebook.player.Logins;
import com.adventurebook.player.Player;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Writes logins to their topic, and reads them from the copy that every backend keeps of it. So a
 * player stays logged in when another backend answers, and when a backend restarts.
 */
@Component
class KafkaLogins implements Logins {

    /** What is stored for a login. */
    record StoredLogin(Player player, Instant expiresAt) {
    }

    private static final Duration TIMEOUT = Duration.ofSeconds(3);
    private static final long CHECK_INTERVAL_MS = 5;
    private static final int SECRET_BYTES = 32;

    private final KafkaTemplate<String, StoredLogin> kafka;
    private final StreamsBuilderFactoryBean streams;
    private final SecureRandom random = new SecureRandom();

    KafkaLogins(KafkaTemplate<String, StoredLogin> kafka, StreamsBuilderFactoryBean streams) {
        this.kafka = kafka;
        this.streams = streams;
    }

    @Override
    public String open(Player player) {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        write(keyOf(secret), new StoredLogin(player, Instant.now().plus(LIFETIME)));
        return secret;
    }

    @Override
    public Optional<Player> find(String secret) {
        return read(keyOf(secret))
                .filter(login -> login.expiresAt().isAfter(Instant.now()))
                .map(StoredLogin::player);
    }

    @Override
    public void close(String secret) {
        String key = keyOf(secret);
        if (read(key).isPresent()) {
            write(key, null);
        }
    }

    /** @param login null to delete it */
    private void write(String key, StoredLogin login) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        try {
            kafka.send(Topics.LOGINS, key, login).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            // The copy follows the topic a moment later, and the player's next request comes at once.
            while (read(key).isPresent() != (login != null)) {
                if (System.nanoTime() > deadline) {
                    throw new AccountsUnavailableException("The login is stored but not known here yet", null);
                }
                Thread.sleep(CHECK_INTERVAL_MS);
            }
        } catch (ExecutionException | TimeoutException | KafkaException e) {
            throw new AccountsUnavailableException("No confirmation that the login is stored", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AccountsUnavailableException("Interrupted while storing a login", e);
        }
    }

    private Optional<StoredLogin> read(String key) {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        try {
            if (kafkaStreams == null) {
                throw new InvalidStateStoreException("The logins are not loaded");
            }
            var logins = kafkaStreams.store(StoreQueryParameters.fromNameAndType(
                    AccountTopology.LOGINS_STORE, QueryableStoreTypes.<String, StoredLogin>keyValueStore()));
            StoredLogin login = logins.get(key);
            // After a start, a missing login could be one that is still on its way.
            if (login == null && kafkaStreams.state() != KafkaStreams.State.RUNNING) {
                throw new InvalidStateStoreException("The logins may not be loaded completely");
            }
            return Optional.ofNullable(login);
        } catch (InvalidStateStoreException e) {
            throw new AccountsUnavailableException("The logins cannot be read now", e);
        }
    }

    /** Only a hash is stored, so that someone who can read the topic cannot log in with what is there. */
    private static String keyOf(String secret) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }
}
