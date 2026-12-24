package com.adventurebook.kafka;

import com.adventurebook.game.GameCommand;
import com.adventurebook.game.GameCommandHandler;
import com.adventurebook.game.GameCommandHandler.Decision;
import com.adventurebook.game.GameEvent;
import com.adventurebook.game.GameEvent.GameSaved;
import com.adventurebook.game.GameReply;
import com.adventurebook.game.PlayerGames;
import com.adventurebook.game.StoredGame;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.Repartitioned;
import org.apache.kafka.streams.processor.api.ContextualProcessor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.Stores;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;

/**
 * Turns each command into a reply and, when it is accepted, an event. The stored game, the event and
 * the reply are committed together or not at all.
 */
@Configuration
@EnableKafkaStreams
class GameTopology {

    /** The current state of each game, by game id. */
    static final String GAMES_STORE = "games";

    /** The games that each player can continue, by player id. Guests are not in it. */
    static final String PLAYER_GAMES_STORE = "player-games";

    /** The added books, by book id. */
    static final String BOOKS_STORE = "books";

    @Autowired
    void addTo(StreamsBuilder builder, GameCommandHandler handler) {
        build(builder, handler);
        AccountTopology.build(builder);
    }

    static void build(StreamsBuilder builder, GameCommandHandler handler) {
        builder.addStateStore(Stores.keyValueStoreBuilder(
                Stores.persistentKeyValueStore(GAMES_STORE), Serdes.String(), JsonSerdes.of(StoredGame.class)));

        KStream<String, Decision> decisions = builder
                .stream(Topics.GAME_COMMANDS, Consumed.with(Serdes.String(), JsonSerdes.of(GameCommand.class)))
                .process(() -> new CommandProcessor(handler), GAMES_STORE);

        decisions.filter((gameId, decision) -> decision.event() != null)
                .mapValues(Decision::event)
                .to(Topics.GAME_EVENTS, Produced.with(Serdes.String(), JsonSerdes.of(GameEvent.class)));
        decisions.mapValues(Decision::reply)
                .to(Topics.GAME_REPLIES, Produced.with(Serdes.String(), JsonSerdes.of(GameReply.class)));

        // The commands are spread over the partitions by game, and this list is per player. So what
        // happened goes through a topic keyed by player first. Kafka Streams creates and cleans it.
        decisions.filter((gameId, decision) -> decision.event() != null && decision.stored().playerId() != null)
                .map((gameId, decision) -> KeyValue.pair(decision.stored().playerId().toString(),
                        new PlayerGames.Update(
                                decision.stored().game(), decision.event().change() instanceof GameSaved)))
                .repartition(Repartitioned.with(Serdes.String(), JsonSerdes.of(PlayerGames.Update.class))
                        .withName(PLAYER_GAMES_STORE))
                .groupByKey()
                .aggregate(() -> PlayerGames.NONE, (playerId, update, games) -> games.after(update),
                        Materialized.<String, PlayerGames>as(Stores.persistentKeyValueStore(PLAYER_GAMES_STORE))
                                .withKeySerde(Serdes.String())
                                .withValueSerde(JsonSerdes.of(PlayerGames.class)));

        // Every backend holds all books, whichever games it has. They are loaded before the first
        // command, so a game in an added book goes on after a restart. The store is in memory, so
        // there is no local copy that could differ from the topic.
        builder.globalTable(Topics.BOOKS, Consumed.with(Serdes.String(), Serdes.ByteArray()),
                Materialized.as(Stores.inMemoryKeyValueStore(BOOKS_STORE)));
    }

    private static class CommandProcessor extends ContextualProcessor<String, GameCommand, String, Decision> {

        private final GameCommandHandler handler;
        private KeyValueStore<String, StoredGame> games;

        CommandProcessor(GameCommandHandler handler) {
            this.handler = handler;
        }

        @Override
        public void init(ProcessorContext<String, Decision> context) {
            super.init(context);
            games = context.getStateStore(GAMES_STORE);
        }

        @Override
        public void process(Record<String, GameCommand> command) {
            Decision decision = handler.handle(games.get(command.key()), command.value());
            if (decision.stored() != null) {
                games.put(command.key(), decision.stored());
            }
            // Keeps the headers, which tell the waiting request that this reply is its own.
            context().forward(command.withValue(decision));
        }
    }
}
