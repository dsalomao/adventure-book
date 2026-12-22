package com.adventurebook.domain;

/** One reason why a book cannot be played. The message is meant for the user. */
public record Violation(Rule rule, String message) {

    public enum Rule {
        NO_BEGINNING,
        SEVERAL_BEGINNINGS,
        NO_ENDING,
        UNKNOWN_NEXT_SECTION,
        NO_OPTIONS,
        DUPLICATE_SECTION_ID
    }
}
