package com.adventurebook.kafka;

/** Topic names. The game topics are keyed by game id, so each game's messages stay in order. */
public final class Topics {

    /** What a player asked for. */
    public static final String GAME_COMMANDS = "game-commands";

    /** What happened in each game. This is the record games are rebuilt from. */
    public static final String GAME_EVENTS = "game-events";

    /** The answer to each command, for the request that is waiting for it. */
    public static final String GAME_REPLIES = "game-replies";

    /** Commands that could not be processed. */
    public static final String GAME_COMMANDS_DLQ = "game-commands-dlq";

    /** The JSON of each book that a user added, keyed by book id. */
    public static final String BOOKS = "books";

    private Topics() {
    }
}
