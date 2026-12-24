package com.adventurebook.kafka;

import com.adventurebook.game.GameQueries;
import com.adventurebook.game.GamesUnavailableException;
import com.adventurebook.game.PlayerGames;
import com.adventurebook.game.StoredGame;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Reads games from the stores of the topology, without a command. */
@Component
class KafkaGameQueries implements GameQueries {

    private final StateStores stores;

    KafkaGameQueries(StateStores stores) {
        this.stores = stores;
    }

    @Override
    public Optional<StoredGame> findById(String gameId) {
        return find(GameTopology.GAMES_STORE, gameId);
    }

    @Override
    public PlayerGames findByPlayer(UUID playerId) {
        return this.<PlayerGames>find(GameTopology.PLAYER_GAMES_STORE, playerId.toString()).orElse(PlayerGames.NONE);
    }

    private <V> Optional<V> find(String storeName, String key) {
        try {
            return stores.find(storeName, key);
        } catch (InvalidStateStoreException e) {
            throw new GamesUnavailableException("The games cannot be read now", e);
        }
    }
}
