package com.adventurebook.game;

/** Thrown when the games cannot be read now, which says nothing about whether a game exists. */
public class GamesUnavailableException extends RuntimeException {

    public GamesUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
