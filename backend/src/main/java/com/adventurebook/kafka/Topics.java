package com.adventurebook.kafka;

/** Topic names. The game topics are keyed by game id, so each game's messages stay in order. */
public final class Topics {

    /** What a player asked for. */
    public static final String GAME_COMMANDS = "game-commands";

    /**
     * What happened in each game, kept as its history. After a restart, games do not come from here but
     * from the changelog topic with which Kafka Streams backs up the "games" store.
     */
    public static final String GAME_EVENTS = "game-events";

    /** The answer to each command, for the request that is waiting for it. */
    public static final String GAME_REPLIES = "game-replies";

    /** Commands that could not be processed. */
    public static final String GAME_COMMANDS_DLQ = "game-commands-dlq";

    /** New accounts, keyed by name in lower case. They hold a hash of the password, never the password. */
    public static final String ACCOUNT_COMMANDS = "account-commands";

    /** Whether each new account was created, for the request that is waiting for it. */
    public static final String ACCOUNT_REPLIES = "account-replies";

    /** Who is logged in, keyed by a hash of the secret in the player's cookie. */
    public static final String LOGINS = "logins";

    /** The JSON of each book that a user added, keyed by book id. */
    public static final String BOOKS = "books";

    private Topics() {
    }
}
