package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.game.GameReply.Accepted;

import java.util.UUID;

/** A game with the last command it accepted, so that a retry of that command gets the same reply. */
public record StoredGame(GameSession game, UUID lastCommandId, Accepted lastReply) {
}
