package com.adventurebook.game;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.util.Objects;
import java.util.UUID;

/** What a player asked for. The type names are stored in Kafka, so renaming a class must not change them. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(GameCommand.StartGame.class),
        @JsonSubTypes.Type(GameCommand.ChooseOption.class),
        @JsonSubTypes.Type(GameCommand.SaveGame.class)})
public sealed interface GameCommand {

    /** Created by the client, which sends the same id again when it retries. */
    UUID commandId();

    String gameId();

    /** Who sent it, or null for a guest. The server takes it from the login, never from the request. */
    UUID playerId();

    @JsonTypeName("StartGame")
    record StartGame(UUID commandId, UUID playerId, String bookId) implements GameCommand {

        public StartGame {
            Objects.requireNonNull(commandId, "commandId");
            Objects.requireNonNull(bookId, "bookId");
        }

        /** The game takes the id of the command that starts it, so a retry finds the same game. */
        @Override
        public String gameId() {
            return commandId.toString();
        }
    }

    /**
     * @param optionIndex position of the option in the current section, starting at 0
     * @param moveNumber  the move number the player saw when choosing
     */
    @JsonTypeName("ChooseOption")
    record ChooseOption(UUID commandId, UUID playerId, String gameId, int optionIndex, int moveNumber)
            implements GameCommand {

        public ChooseOption {
            Objects.requireNonNull(commandId, "commandId");
            Objects.requireNonNull(gameId, "gameId");
        }
    }

    /** Makes a game the one that the player continues in its book. A guest's game becomes the player's. */
    @JsonTypeName("SaveGame")
    record SaveGame(UUID commandId, UUID playerId, String gameId) implements GameCommand {

        public SaveGame {
            Objects.requireNonNull(commandId, "commandId");
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(gameId, "gameId");
        }
    }
}
