package com.adventurebook.domain;

/** What happens to the player when they pick an option. */
public record Consequence(ConsequenceType type, int value, String text) {

    public Consequence {
        // A negative loss would heal the player, so the sign lives in the type only.
        if (value < 0) {
            throw new IllegalArgumentException("Consequence value must not be negative: " + value);
        }
    }
}
