package com.adventurebook.kafka;

import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.KeyQueryMetadata;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.apache.kafka.streams.state.HostInfo;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Reads from the stores that the topologies keep. One backend holds every store completely. Several
 * share them out by key, and then the one that holds a key is asked for it. For that, each needs the
 * address where the others reach it, in the Kafka Streams setting "application.server".
 */
@Component
class StateStores {

    private final StreamsBuilderFactoryBean streams;
    private final OtherBackends others;
    private final HostInfo self;

    StateStores(StreamsBuilderFactoryBean streams, OtherBackends others,
            @Value("${spring.kafka.streams.properties." + StreamsConfig.APPLICATION_SERVER_CONFIG + ":}") String self) {
        this.streams = streams;
        this.others = others;
        this.self = HostInfo.buildFromEndpoint(self);
    }

    /** @throws InvalidStateStoreException when the store cannot be read now */
    <V> Optional<V> find(String storeName, String key, Class<V> type) {
        KafkaStreams kafkaStreams = running();
        if (self == null) {
            return read(kafkaStreams, parameters(storeName), key);
        }
        KeyQueryMetadata place = placeOf(kafkaStreams, storeName, key);
        return place.activeHost().equals(self)
                ? read(kafkaStreams, parameters(storeName).withPartition(place.partition()), key)
                : others.find(place.activeHost(), storeName, key, type);
    }

    /**
     * Reads a key that another backend expects here. Never asks a third one, so that two backends
     * that disagree about the place of a key cannot send a request back and forth.
     *
     * @throws InvalidStateStoreException when the key is not here, or not yet
     */
    <V> Optional<V> findHere(String storeName, String key) {
        KafkaStreams kafkaStreams = running();
        int partition = placeOf(kafkaStreams, storeName, key).partition();
        // Without the partition, a key that has moved away would look like one that does not exist.
        return read(kafkaStreams, parameters(storeName).withPartition(partition), key);
    }

    private KafkaStreams running() {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        // Until everything is loaded, a missing value could be one that is still on its way.
        if (kafkaStreams == null || kafkaStreams.state() != KafkaStreams.State.RUNNING) {
            throw new InvalidStateStoreException("The stores are not loaded");
        }
        return kafkaStreams;
    }

    private static KeyQueryMetadata placeOf(KafkaStreams kafkaStreams, String storeName, String key) {
        KeyQueryMetadata place = kafkaStreams.queryMetadataForKey(storeName, key, new StringSerializer());
        if (place == null || place.equals(KeyQueryMetadata.NOT_AVAILABLE)) {
            throw new InvalidStateStoreException("It is not known now which backend has the store " + storeName);
        }
        return place;
    }

    private static StoreQueryParameters<ReadOnlyKeyValueStore<String, Object>> parameters(String storeName) {
        return StoreQueryParameters.fromNameAndType(storeName, QueryableStoreTypes.keyValueStore());
    }

    @SuppressWarnings("unchecked")
    private static <V> Optional<V> read(KafkaStreams kafkaStreams,
            StoreQueryParameters<ReadOnlyKeyValueStore<String, Object>> parameters, String key) {
        return Optional.ofNullable((V) kafkaStreams.store(parameters).get(key));
    }
}
