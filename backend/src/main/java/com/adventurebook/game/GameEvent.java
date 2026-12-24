package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.MoveResult.MoveMade;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.util.UUID;

/**
 * Something that happened in a game. Each accepted command gives exactly one event.
 *
 * @param playerId      who did it, or null for a guest. An id and not a name, because events are kept forever
 * @param schemaVersion events are kept forever, so a reader must be able to tell old formats apart.
 *                      Version 1 had no player and no {@link GameSaved}.
 */
public record GameEvent(UUID eventId, UUID commandId, UUID playerId, int schemaVersion, Change change) {

    public static final int SCHEMA_VERSION = 2;

    static GameEvent of(GameCommand command, Change change) {
        return new GameEvent(UUID.randomUUID(), command.commandId(), command.playerId(), SCHEMA_VERSION, change);
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
    @JsonSubTypes({
            @JsonSubTypes.Type(GameStarted.class),
            @JsonSubTypes.Type(OptionChosen.class),
            @JsonSubTypes.Type(GameSaved.class)})
    public sealed interface Change {
    }

    /** @param game the state the game starts in */
    @JsonTypeName("GameStarted")
    public record GameStarted(GameSession game) implements Change {
    }

    /** @param move what the choice did to the player */
    @JsonTypeName("OptionChosen")
    public record OptionChosen(MoveMade move) implements Change {
    }

    /** @param moveNumber the last move of the game when the player saved it */
    @JsonTypeName("GameSaved")
    public record GameSaved(int moveNumber) implements Change {
    }
}
