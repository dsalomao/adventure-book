package com.adventurebook.game;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.domain.Option;
import com.adventurebook.domain.Section;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.game.GameReply.Rejected;
import com.adventurebook.library.BookCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/games")
class GameController {

    private static final Logger LOG = LoggerFactory.getLogger(GameController.class);

    private final GameCommands commands;
    private final BookCatalog books;

    GameController(GameCommands commands, BookCatalog books) {
        this.commands = commands;
        this.books = books;
    }

    record StartGameRequest(UUID commandId, String bookId) {
    }

    @PostMapping
    ResponseEntity<?> start(@RequestBody StartGameRequest request) {
        if (request.commandId() == null || request.bookId() == null) {
            return problem(HttpStatus.BAD_REQUEST, "commandId and bookId are required");
        }
        return switch (commands.send(new StartGame(request.commandId(), request.bookId()))) {
            case Accepted accepted -> ResponseEntity.status(HttpStatus.CREATED).body(view(accepted.game()));
            case Rejected rejected -> refusal(rejected);
        };
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> noReply(NoReplyException e) {
        LOG.warn(e.getMessage(), e.getCause());
        return problem(HttpStatus.SERVICE_UNAVAILABLE,
                "The game did not answer in time. Try again with the same commandId.");
    }

    private GameView view(GameSession game) {
        Book book = books.findById(game.bookId()).orElseThrow().book();
        return GameView.of(game, book);
    }

    private static ResponseEntity<ProblemDetail> refusal(Rejected rejected) {
        ResponseEntity<ProblemDetail> response = switch (rejected.reason()) {
            case UNKNOWN_BOOK -> problem(HttpStatus.NOT_FOUND, "There is no such book");
            case BOOK_NOT_PLAYABLE -> problem(HttpStatus.CONFLICT, "This book cannot be played");
            case GAME_ALREADY_STARTED -> problem(HttpStatus.CONFLICT, "This game has already started");
        };
        response.getBody().setProperty("reason", rejected.reason());
        if (!rejected.problems().isEmpty()) {
            response.getBody().setProperty("problems", rejected.problems());
        }
        return response;
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
    }

    /** What the player may see. Consequences and section numbers stay on the server. */
    record GameView(
            String id,
            String bookId,
            String bookTitle,
            int health,
            int moveNumber,
            GameStatus status,
            String text,
            List<String> options) {

        static GameView of(GameSession game, Book book) {
            Section section = book.section(game.sectionId());
            return new GameView(
                    game.id(),
                    book.id(),
                    book.title(),
                    game.health(),
                    game.moveNumber(),
                    game.status(),
                    section.text(),
                    section.options().stream().map(Option::description).toList());
        }
    }
}
