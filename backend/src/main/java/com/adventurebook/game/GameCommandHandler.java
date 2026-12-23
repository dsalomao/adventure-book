package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.MoveResult;
import com.adventurebook.domain.MoveResult.MoveMade;
import com.adventurebook.game.GameCommand.ChooseOption;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameEvent.Change;
import com.adventurebook.game.GameEvent.GameStarted;
import com.adventurebook.game.GameEvent.OptionChosen;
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
            case ChooseOption choice -> choose(current, choice);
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
        return accept(command, game, new GameStarted(game));
    }

    private Decision choose(StoredGame current, ChooseOption command) {
        if (current == null) {
            return Decision.replyOnly(new Rejected(Reason.UNKNOWN_GAME));
        }
        GameSession game = current.game();
        // The book was playable when the game started, but its file may have changed since.
        Optional<LibraryBook> book = books.findById(game.bookId());
        if (book.isEmpty()) {
            return Decision.replyOnly(new Rejected(Reason.UNKNOWN_BOOK));
        }
        if (!book.get().playable()) {
            return Decision.replyOnly(new Rejected(Reason.BOOK_NOT_PLAYABLE, book.get().problems()));
        }
        return switch (game.choose(book.get().book(), command.optionIndex(), command.moveNumber())) {
            case MoveMade move -> accept(command, game.apply(move), new OptionChosen(move));
            case MoveResult.Rejected rejected -> Decision.replyOnly(new Rejected(switch (rejected.reason()) {
                case GAME_OVER -> Reason.GAME_OVER;
                case WRONG_MOVE_NUMBER -> Reason.WRONG_MOVE_NUMBER;
                case UNKNOWN_OPTION -> Reason.UNKNOWN_OPTION;
            }));
        };
    }

    private static Decision accept(GameCommand command, GameSession game, Change change) {
        GameReply reply = new Accepted(game);
        return new Decision(
                reply,
                GameEvent.of(command, change),
                new StoredGame(game, command.commandId(), reply));
    }
}
