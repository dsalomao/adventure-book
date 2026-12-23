package com.adventurebook.domain;

import java.util.List;

/** Thrown when a game is started on a book that breaks the validity rules. */
public class InvalidBookException extends RuntimeException {

    private final List<Violation> violations;

    public InvalidBookException(String bookId, List<Violation> violations) {
        super("Book " + bookId + " cannot be played: " + violations);
        this.violations = violations;
    }

    public List<Violation> violations() {
        return violations;
    }
}
