package com.adventurebook.player;

import java.io.Serializable;
import java.util.UUID;

/** Who is logged in. The id goes into commands and events, and is never shown to a client. */
public record Player(UUID id, String name) implements Serializable {

    /** Where the HTTP session keeps the player. A guest has none. */
    public static final String SESSION_ATTRIBUTE = "player";
}
