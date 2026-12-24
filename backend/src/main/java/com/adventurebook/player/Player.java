package com.adventurebook.player;

import java.util.UUID;

/** Who is logged in. The id goes into commands and events, and is never shown to a client. */
public record Player(UUID id, String name) {
}
