package com.adventurebook.kafka;

import com.adventurebook.library.AddedBooks;
import com.adventurebook.library.BookReader;
import com.adventurebook.library.BooksUnavailableException;
import com.adventurebook.library.LibraryBook;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Writes added books to their topic, and reads them from the copy that every backend keeps of it. */
@Component
class KafkaAddedBooks implements AddedBooks {

    static final Duration TIMEOUT = Duration.ofSeconds(3);
    private static final long CHECK_INTERVAL_MS = 10;

    private final KafkaTemplate<String, byte[]> kafka;
    private final StreamsBuilderFactoryBean streams;
    private final BookReader reader = new BookReader();

    /** Every move looks up its book. An id always has the same content, so it is parsed only once. */
    private final Map<String, LibraryBook> parsed = new ConcurrentHashMap<>();

    KafkaAddedBooks(KafkaTemplate<String, byte[]> kafka, StreamsBuilderFactoryBean streams) {
        this.kafka = kafka;
        this.streams = streams;
    }

    @Override
    public List<LibraryBook> findAll() {
        List<LibraryBook> books = new ArrayList<>();
        try (KeyValueIterator<String, byte[]> entries = store().all()) {
            while (entries.hasNext()) {
                KeyValue<String, byte[]> entry = entries.next();
                books.add(parse(entry.key, entry.value));
            }
        } catch (InvalidStateStoreException e) {
            throw new BooksUnavailableException("The added books cannot be read now", e);
        }
        return books;
    }

    @Override
    public Optional<LibraryBook> findById(String id) {
        LibraryBook known = parsed.get(id);
        if (known != null) {
            return Optional.of(known);
        }
        try {
            return Optional.ofNullable(store().get(id)).map(json -> parse(id, json));
        } catch (InvalidStateStoreException e) {
            throw new BooksUnavailableException("The added books cannot be read now", e);
        }
    }

    @Override
    public void add(String id, byte[] json) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        try {
            kafka.send(Topics.BOOKS, id, json).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            // The copy follows the topic a moment later, and the user goes straight to the library.
            while (findById(id).isEmpty()) {
                if (System.nanoTime() > deadline) {
                    throw new BooksUnavailableException("Book " + id + " is stored but not listed yet", null);
                }
                Thread.sleep(CHECK_INTERVAL_MS);
            }
        } catch (ExecutionException | TimeoutException | KafkaException e) {
            throw new BooksUnavailableException("No confirmation that book " + id + " is stored", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BooksUnavailableException("Interrupted while adding book " + id, e);
        }
    }

    private LibraryBook parse(String id, byte[] json) {
        // Only playable books are added, but the rules can become stricter later.
        return parsed.computeIfAbsent(id, key -> reader.readForListing(key, "Unreadable book", json));
    }

    private ReadOnlyKeyValueStore<String, byte[]> store() {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        if (kafkaStreams == null) {
            throw new BooksUnavailableException("The added books are not loaded", null);
        }
        return kafkaStreams.store(StoreQueryParameters.fromNameAndType(
                GameTopology.BOOKS_STORE, QueryableStoreTypes.keyValueStore()));
    }
}
