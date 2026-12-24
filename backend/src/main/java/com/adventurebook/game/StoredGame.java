package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.game.GameReply.Accepted;

import java.util.UUID;

/** A game with the last command it accepted, so that a retry of that command gets the same reply. */
public record StoredGame(GameSession game, UUID lastCommandId, Accepted lastReply) {

    /** Whose game it is, or null for a guest's. */
    public UUID playerId() {
        return lastReply.playerId();
    }

    /** A guest's game is open to everyone who has its address, and a player's only to that player. */
    public boolean isOpenTo(UUID playerId) {
        return playerId() == null || playerId().equals(playerId);
    }
}
