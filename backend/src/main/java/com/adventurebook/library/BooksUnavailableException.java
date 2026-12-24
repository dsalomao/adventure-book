package com.adventurebook.library;

/** Thrown when the added books cannot be read or stored now. Trying again later is safe. */
public class BooksUnavailableException extends RuntimeException {

    public BooksUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
