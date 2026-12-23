package com.adventurebook.game;

import java.util.Optional;

/** Reads games without changing them, wherever they are stored. */
public interface GameQueries {

    /**
     * Finds a game as it was after the last choice.
     *
     * @throws GamesUnavailableException when it is not known now whether the game exists
     */
    Optional<StoredGame> findById(String gameId);
}
