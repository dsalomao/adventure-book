package com.adventurebook.game;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.domain.MoveResult.MoveMade;
import com.adventurebook.domain.Option;
import com.adventurebook.domain.Section;
import com.adventurebook.game.GameCommand.ChooseOption;
import com.adventurebook.game.GameCommand.SaveGame;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.game.GameReply.Reason;
import com.adventurebook.game.GameReply.Rejected;
import com.adventurebook.library.BookCatalog;
import com.adventurebook.library.BooksUnavailableException;
import com.adventurebook.library.LibraryBook;
import com.adventurebook.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/games")
class GameController {

    private static final Logger LOG = LoggerFactory.getLogger(GameController.class);

    private final GameCommands commands;
    private final GameQueries games;
    private final BookCatalog books;

    GameController(GameCommands commands, GameQueries games, BookCatalog books) {
        this.commands = commands;
        this.games = games;
        this.books = books;
    }

    record StartGameRequest(UUID commandId, String bookId) {
    }

    @PostMapping
    ResponseEntity<?> start(
            @RequestBody StartGameRequest request,
            @SessionAttribute(name = Player.SESSION_ATTRIBUTE, required = false) Player player) {
        if (request.commandId() == null || request.bookId() == null) {
            return problem(HttpStatus.BAD_REQUEST, "commandId and bookId are required");
        }
        return switch (commands.send(new StartGame(request.commandId(), idOf(player), request.bookId()))) {
            case Accepted accepted -> ResponseEntity.status(HttpStatus.CREATED).body(view(accepted));
            case Rejected rejected -> refusal(rejected);
        };
    }

    /** Shows a saved game the way the reply to its last command did. */
    @GetMapping("/{gameId}")
    ResponseEntity<?> game(
            @PathVariable UUID gameId,
            @SessionAttribute(name = Player.SESSION_ATTRIBUTE, required = false) Player player) {
        Optional<StoredGame> stored = games.findById(gameId.toString());
        if (stored.isEmpty()) {
            return refusal(new Rejected(Reason.UNKNOWN_GAME));
        }
        if (!stored.get().isOpenTo(idOf(player))) {
            return refusal(new Rejected(Reason.NOT_YOUR_GAME));
        }
        // The book was playable when the game started, but its file may have changed since.
        Optional<LibraryBook> book = books.findById(stored.get().game().bookId());
        if (book.isEmpty()) {
            return refusal(new Rejected(Reason.UNKNOWN_BOOK));
        }
        if (!book.get().playable()) {
            return refusal(new Rejected(Reason.BOOK_NOT_PLAYABLE, book.get().problems()));
        }
        return ResponseEntity.ok(view(stored.get().lastReply()));
    }

    /** The numbers are objects, so that a missing one is refused and not read as 0. */
    record ChooseOptionRequest(UUID commandId, Integer moveNumber, Integer optionIndex) {
    }

    @PostMapping("/{gameId}/choices")
    ResponseEntity<?> choose(
            @PathVariable UUID gameId,
            @RequestBody ChooseOptionRequest request,
            @SessionAttribute(name = Player.SESSION_ATTRIBUTE, required = false) Player player) {
        if (request.commandId() == null || request.moveNumber() == null || request.optionIndex() == null) {
            return problem(HttpStatus.BAD_REQUEST, "commandId, moveNumber and optionIndex are required");
        }
        var command = new ChooseOption(
                request.commandId(), idOf(player), gameId.toString(), request.optionIndex(), request.moveNumber());
        return switch (commands.send(command)) {
            case Accepted accepted -> ResponseEntity.ok(view(accepted));
            case Rejected rejected -> refusal(rejected);
        };
    }

    /** The ids of the games that the player can continue, by book id. */
    @GetMapping
    ResponseEntity<?> saved(@SessionAttribute(name = Player.SESSION_ATTRIBUTE, required = false) Player player) {
        if (player == null) {
            return loginRequired();
        }
        return ResponseEntity.ok(games.findByPlayer(player.id()).gameIds());
    }

    record SaveGameRequest(UUID commandId) {
    }

    @PostMapping("/{gameId}/save")
    ResponseEntity<?> save(
            @PathVariable UUID gameId,
            @RequestBody SaveGameRequest request,
            @SessionAttribute(name = Player.SESSION_ATTRIBUTE, required = false) Player player) {
        if (player == null) {
            return loginRequired();
        }
        if (request.commandId() == null) {
            return problem(HttpStatus.BAD_REQUEST, "commandId is required");
        }
        return switch (commands.send(new SaveGame(request.commandId(), player.id(), gameId.toString()))) {
            case Accepted accepted -> ResponseEntity.ok(view(accepted));
            case Rejected rejected -> refusal(rejected);
        };
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> noReply(NoReplyException e) {
        LOG.warn(e.getMessage(), e.getCause());
        return problem(HttpStatus.SERVICE_UNAVAILABLE,
                "The game did not answer in time. Try again with the same commandId.");
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> unavailable(GamesUnavailableException e) {
        LOG.warn(e.getMessage(), e.getCause());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "The saved games cannot be read now. Try again.");
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> unavailable(BooksUnavailableException e) {
        LOG.warn(e.getMessage(), e.getCause());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "The books cannot be read now. Try again.");
    }

    private GameView view(Accepted accepted) {
        Book book = books.findById(accepted.game().bookId()).orElseThrow().book();
        return GameView.of(accepted, book);
    }

    private static ResponseEntity<ProblemDetail> refusal(Rejected rejected) {
        ResponseEntity<ProblemDetail> response = switch (rejected.reason()) {
            case UNKNOWN_BOOK -> problem(HttpStatus.NOT_FOUND, "There is no such book");
            case BOOK_NOT_PLAYABLE -> problem(HttpStatus.CONFLICT, "This book cannot be played");
            case GAME_ALREADY_STARTED -> problem(HttpStatus.CONFLICT, "This game has already started");
            case UNKNOWN_GAME -> problem(HttpStatus.NOT_FOUND, "There is no such game");
            case NOT_YOUR_GAME -> problem(HttpStatus.FORBIDDEN,
                    "This game belongs to a player who is not logged in here");
            case GAME_OVER -> problem(HttpStatus.CONFLICT, "This game is over");
            case WRONG_MOVE_NUMBER -> problem(HttpStatus.CONFLICT, "This choice is not for the current move");
            case UNKNOWN_OPTION -> problem(HttpStatus.BAD_REQUEST, "There is no such option");
        };
        response.getBody().setProperty("reason", rejected.reason());
        if (!rejected.problems().isEmpty()) {
            response.getBody().setProperty("problems", rejected.problems());
        }
        return response;
    }

    private static ResponseEntity<ProblemDetail> loginRequired() {
        return problem(HttpStatus.UNAUTHORIZED, "Log in first");
    }

    private static UUID idOf(Player player) {
        return player == null ? null : player.id();
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
    }

    /**
     * What the player may see. Section numbers, and what an option would do, stay on the server.
     *
     * @param guest       whether the game belongs to no player, so that only the browser remembers it
     * @param consequence what the last choice did to the player, or null when it did nothing
     */
    record GameView(
            String id,
            boolean guest,
            String bookId,
            String bookTitle,
            int health,
            int maxHealth,
            int moveNumber,
            GameStatus status,
            ConsequenceView consequence,
            String text,
            List<String> options) {

        static GameView of(Accepted accepted, Book book) {
            GameSession game = accepted.game();
            Section section = book.section(game.sectionId());
            // A player who died stays in a section that still has options, but can take none of them.
            List<Option> options = game.status() == GameStatus.IN_PROGRESS ? section.options() : List.of();
            return new GameView(
                    game.id(),
                    accepted.playerId() == null,
                    book.id(),
                    book.title(),
                    game.health(),
                    GameSession.MAX_HEALTH,
                    game.moveNumber(),
                    game.status(),
                    ConsequenceView.of(accepted.move()),
                    section.text(),
                    options.stream().map(Option::description).toList());
        }
    }

    /**
     * @param text         null when the book does not describe the consequence
     * @param healthChange what the player really lost or gained, which the limits of health can make
     *                     smaller than what the book says
     */
    record ConsequenceView(String text, int healthChange) {

        static ConsequenceView of(MoveMade move) {
            if (move == null) {
                return null;
            }
            int healthChange = move.healthAfter() - move.healthBefore();
            if (move.consequenceText() == null && healthChange == 0) {
                return null;
            }
            return new ConsequenceView(move.consequenceText(), healthChange);
        }
    }
}
