package com.adventurebook.domain;

/** The answer to a chosen option: either the move happened, or it was refused and nothing changed. */
public sealed interface MoveResult {

    /**
     * An accepted move, with everything needed to rebuild the game after it.
     *
     * @param moveNumber      the game's move number after this move
     * @param toSectionId     equal to {@code fromSectionId} when the player died on the way
     * @param consequenceText null when the option had no consequence
     */
    record MoveMade(
            String gameId,
            int moveNumber,
            int optionIndex,
            int fromSectionId,
            int toSectionId,
            int healthBefore,
            int healthAfter,
            String consequenceText,
            GameStatus status) implements MoveResult {
    }

    record Rejected(Reason reason) implements MoveResult {
    }

    enum Reason {
        GAME_OVER,
        WRONG_MOVE_NUMBER,
        UNKNOWN_OPTION
    }
}
