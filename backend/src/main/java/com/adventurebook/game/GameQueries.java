package com.adventurebook.game;

import java.util.Optional;
import java.util.UUID;

/** Reads games without changing them, wherever they are stored. */
public interface GameQueries {

    /**
     * Finds a game as it was after the last choice.
     *
     * @throws GamesUnavailableException when it is not known now whether the game exists
     */
    Optional<StoredGame> findById(String gameId);

    /**
     * Finds the games that a player can continue.
     *
     * @throws GamesUnavailableException when it is not known now which games the player has
     */
    PlayerGames findByPlayer(UUID playerId);
}
