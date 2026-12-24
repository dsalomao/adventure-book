package com.adventurebook.kafka;

import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Reads directly from the stores that the topologies keep. This works because there is one backend,
 * which holds every store completely. Several would have to ask each other.
 */
@Component
class StateStores {

    private final StreamsBuilderFactoryBean streams;

    StateStores(StreamsBuilderFactoryBean streams) {
        this.streams = streams;
    }

    /** @throws InvalidStateStoreException when the store cannot be read now */
    <V> Optional<V> find(String storeName, String key) {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        // Until everything is loaded, a missing value could be one that is still on its way.
        if (kafkaStreams == null || kafkaStreams.state() != KafkaStreams.State.RUNNING) {
            throw new InvalidStateStoreException("The stores are not loaded");
        }
        ReadOnlyKeyValueStore<String, V> store = kafkaStreams.store(StoreQueryParameters
                .fromNameAndType(storeName, QueryableStoreTypes.keyValueStore()));
        return Optional.ofNullable(store.get(key));
    }
}
