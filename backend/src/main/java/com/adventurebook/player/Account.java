package com.adventurebook.player;

import java.util.Locale;
import java.util.UUID;

/** @param passwordHash the only form in which a password is stored or sent to Kafka */
public record Account(UUID playerId, String name, String passwordHash) {

    /** Names that differ only in case are the same, so that nobody can pose as another player. */
    public static String keyOf(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
