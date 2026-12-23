package com.adventurebook.library;

/** Thrown when a file is not a book at all. The message is meant for the user. */
class UnreadableBookException extends RuntimeException {

    UnreadableBookException(String message) {
        super(message);
    }

    UnreadableBookException(String message, Throwable cause) {
        super(message, cause);
    }
}
