package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.MoveResult.MoveMade;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.util.List;
import java.util.UUID;

/** The answer to a command. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({@JsonSubTypes.Type(GameReply.Accepted.class), @JsonSubTypes.Type(GameReply.Rejected.class)})
public sealed interface GameReply {

    /**
     * @param game     the state after the command
     * @param move     the last move, or null when none was made yet
     * @param playerId whose game it is, or null for a guest's
     */
    @JsonTypeName("Accepted")
    record Accepted(GameSession game, MoveMade move, UUID playerId) implements GameReply {
    }

    /** @param problems why the book cannot be played, and empty for the other reasons */
    @JsonTypeName("Rejected")
    record Rejected(Reason reason, List<String> problems) implements GameReply {

        Rejected(Reason reason) {
            this(reason, List.of());
        }
    }

    enum Reason {
        UNKNOWN_BOOK,
        BOOK_NOT_PLAYABLE,
        GAME_ALREADY_STARTED,
        UNKNOWN_GAME,
        NOT_YOUR_GAME,
        GAME_OVER,
        WRONG_MOVE_NUMBER,
        UNKNOWN_OPTION
    }
}
