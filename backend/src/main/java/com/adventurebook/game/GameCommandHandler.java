package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameEvent.GameStarted;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.game.GameReply.Reason;
import com.adventurebook.game.GameReply.Rejected;
import com.adventurebook.library.BookCatalog;
import com.adventurebook.library.LibraryBook;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Decides what a command does to a game. It stores and sends nothing itself. */
@Component
public class GameCommandHandler {

    /**
     * @param event  null when nothing happened: the command was refused, or is a retry
     * @param stored the state to store, or null when it did not change
     */
    public record Decision(GameReply reply, GameEvent event, StoredGame stored) {

        private static Decision replyOnly(GameReply reply) {
            return new Decision(reply, null, null);
        }
    }

    private final BookCatalog books;

    public GameCommandHandler(BookCatalog books) {
        this.books = books;
    }

    /** @param current the game the command is for, or null when it does not exist */
    public Decision handle(StoredGame current, GameCommand command) {
        if (current != null && current.lastCommandId().equals(command.commandId())) {
            return Decision.replyOnly(current.lastReply());
        }
        return switch (command) {
            case StartGame start -> start(current, start);
        };
    }

    private Decision start(StoredGame current, StartGame command) {
        if (current != null) {
            return Decision.replyOnly(new Rejected(Reason.GAME_ALREADY_STARTED));
        }
        Optional<LibraryBook> found = books.findById(command.bookId());
        if (found.isEmpty()) {
            return Decision.replyOnly(new Rejected(Reason.UNKNOWN_BOOK));
        }
        LibraryBook book = found.get();
        if (!book.playable()) {
            return Decision.replyOnly(new Rejected(Reason.BOOK_NOT_PLAYABLE, book.problems()));
        }
        GameSession game = GameSession.start(command.gameId(), book.book());
        GameReply reply = new Accepted(game);
        return new Decision(
                reply,
                GameEvent.of(command, new GameStarted(game)),
                new StoredGame(game, command.commandId(), reply));
    }
}
