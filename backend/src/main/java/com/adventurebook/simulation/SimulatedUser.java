package com.adventurebook.simulation;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.game.GameCommand;
import com.adventurebook.game.GameCommand.ChooseOption;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameCommands;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.library.BookCatalog;
import com.adventurebook.library.LibraryBook;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Plays one game after the other, with random choices. It sends the same commands as a player who is
 * logged in, but has no account. Only one thread at a time may use it.
 */
class SimulatedUser {

    /** The first half of the id of every simulated user. The second half is the number of the user. */
    private static final long ID_PREFIX = 0x51D0_0000_0000_4000L;

    private final UUID id;
    private final GameCommands commands;
    private final BookCatalog books;

    /** Null before the first game, and when the last one cannot go on. */
    private GameSession game;

    /** A command without an answer may have been processed, so it is sent again and not replaced. */
    private GameCommand unanswered;

    SimulatedUser(int number, GameCommands commands, BookCatalog books) {
        this.id = new UUID(ID_PREFIX, number);
        this.commands = commands;
        this.books = books;
    }

    /** The name to show for a player in an event. */
    static String nameOf(UUID playerId) {
        if (playerId == null) {
            return "Guest";
        }
        return playerId.getMostSignificantBits() == ID_PREFIX
                ? "User " + playerId.getLeastSignificantBits()
                : "Player";
    }

    /**
     * Sends one command and waits for the reply.
     *
     * @throws com.adventurebook.game.NoReplyException when no reply came. The next call tries again.
     */
    void act() {
        if (unanswered == null) {
            unanswered = nextCommand();
        }
        game = commands.send(unanswered) instanceof Accepted accepted ? accepted.game() : null;
        unanswered = null;
    }

    private GameCommand nextCommand() {
        if (game == null || game.status() != GameStatus.IN_PROGRESS) {
            List<LibraryBook> playable = books.findAll().stream().filter(LibraryBook::playable).toList();
            return new StartGame(UUID.randomUUID(), id, playable.get(random(playable.size())).id());
        }
        int options = books.findById(game.bookId()).orElseThrow().book().section(game.sectionId()).options().size();
        return new ChooseOption(UUID.randomUUID(), id, game.id(), random(options), game.moveNumber());
    }

    private static int random(int bound) {
        return ThreadLocalRandom.current().nextInt(bound);
    }
}
