package com.adventurebook.game;

/** Thrown when it is not known whether a command was processed. */
public class NoReplyException extends RuntimeException {

    public NoReplyException(GameCommand command, Throwable cause) {
        super("No reply to command " + command.commandId(), cause);
    }
}
