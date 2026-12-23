package com.adventurebook.game;

/** Where players' commands go, whatever processes and stores them. */
public interface GameCommands {

    /**
     * Sends a command and waits for its reply.
     *
     * @throws NoReplyException when no reply came in time. The command may still be processed, so
     *                          the only safe retry is one with the same command id.
     */
    GameReply send(GameCommand command);
}
