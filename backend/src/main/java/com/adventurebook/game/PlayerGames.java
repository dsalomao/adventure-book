package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;

import java.util.HashMap;
import java.util.Map;

/**
 * The games that one player can continue.
 *
 * @param gameIds the id of the game to continue in each book, by book id
 */
public record PlayerGames(Map<String, String> gameIds) {

    public static final PlayerGames NONE = new PlayerGames(Map.of());

    /**
     * What a command did to a game of the player.
     *
     * @param saved whether the player asked to keep this game
     */
    public record Update(GameSession game, boolean saved) {
    }

    /**
     * The game played last is the one to continue. A new game replaces an earlier one only at its
     * first choice, or when the player saves it, so starting over by mistake costs nothing.
     */
    public PlayerGames after(Update update) {
        GameSession game = update.game();
        Map<String, String> next = new HashMap<>(gameIds);
        if (game.status() != GameStatus.IN_PROGRESS) {
            next.remove(game.bookId(), game.id());
        } else if (game.moveNumber() > 0 || update.saved()) {
            next.put(game.bookId(), game.id());
        } else {
            next.putIfAbsent(game.bookId(), game.id());
        }
        return new PlayerGames(next);
    }
}
