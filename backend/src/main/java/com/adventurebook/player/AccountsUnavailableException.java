package com.adventurebook.player;

/** Thrown when the accounts gave no answer, which says nothing about whether an account exists. */
public class AccountsUnavailableException extends RuntimeException {

    public AccountsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
