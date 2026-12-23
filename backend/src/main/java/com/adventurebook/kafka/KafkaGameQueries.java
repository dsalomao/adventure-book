package com.adventurebook.kafka;

import com.adventurebook.game.GameQueries;
import com.adventurebook.game.GamesUnavailableException;
import com.adventurebook.game.StoredGame;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Reads games directly from the store that the topology keeps, without a command. This works because
 * there is one backend, which holds every game. Several would have to ask each other.
 */
@Component
class KafkaGameQueries implements GameQueries {

    private final StreamsBuilderFactoryBean streams;

    KafkaGameQueries(StreamsBuilderFactoryBean streams) {
        this.streams = streams;
    }

    @Override
    public Optional<StoredGame> findById(String gameId) {
        KafkaStreams kafkaStreams = streams.getKafkaStreams();
        // Until everything is loaded, a missing game could be one that is still on its way.
        if (kafkaStreams == null || kafkaStreams.state() != KafkaStreams.State.RUNNING) {
            throw new GamesUnavailableException("The games are not loaded", null);
        }
        try {
            ReadOnlyKeyValueStore<String, StoredGame> games = kafkaStreams.store(StoreQueryParameters
                    .fromNameAndType(GameTopology.GAMES_STORE, QueryableStoreTypes.keyValueStore()));
            return Optional.ofNullable(games.get(gameId));
        } catch (InvalidStateStoreException e) {
            throw new GamesUnavailableException("The games cannot be read now", e);
        }
    }
}
