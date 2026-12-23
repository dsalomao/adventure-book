package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameCommandHandler.Decision;
import com.adventurebook.game.GameEvent.GameStarted;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.game.GameReply.Reason;
import com.adventurebook.game.GameReply.Rejected;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GameCommandHandlerTest {

    private static final UUID COMMAND_ID = UUID.randomUUID();

    private final GameCommandHandler handler = new GameCommandHandler(TestBooks.CATALOG);

    @Test
    void startsAGameAtTheBeginningOfTheBook() {
        Decision decision = handler.handle(null, new StartGame(COMMAND_ID, "good"));

        var game = new GameSession(COMMAND_ID.toString(), "good", 7, 10, 0, GameStatus.IN_PROGRESS);
        assertThat(decision.reply()).isEqualTo(new Accepted(game));
        assertThat(decision.stored()).isEqualTo(new StoredGame(game, COMMAND_ID, new Accepted(game)));
        assertThat(decision.event().commandId()).isEqualTo(COMMAND_ID);
        assertThat(decision.event().change()).isEqualTo(new GameStarted(game));
    }

    @Test
    void answersARetryWithTheFirstReplyAndChangesNothing() {
        var command = new StartGame(COMMAND_ID, "good");
        Decision first = handler.handle(null, command);

        Decision retry = handler.handle(first.stored(), command);

        assertThat(retry).isEqualTo(new Decision(first.reply(), null, null));
    }

    @Test
    void refusesToStartAGameThatHasMovedOn() {
        var command = new StartGame(COMMAND_ID, "good");
        StoredGame started = handler.handle(null, command).stored();
        var movedOn = new StoredGame(started.game(), UUID.randomUUID(), started.lastReply());

        assertRefused(handler.handle(movedOn, command), new Rejected(Reason.GAME_ALREADY_STARTED));
    }

    @Test
    void refusesABookThatDoesNotExist() {
        assertRefused(handler.handle(null, new StartGame(COMMAND_ID, "missing")),
                new Rejected(Reason.UNKNOWN_BOOK));
    }

    @Test
    void refusesABookThatIsNotPlayableAndSaysWhy() {
        assertRefused(handler.handle(null, new StartGame(COMMAND_ID, "broken")),
                new Rejected(Reason.BOOK_NOT_PLAYABLE, List.of("The file is empty")));
    }

    private static void assertRefused(Decision decision, Rejected reply) {
        assertThat(decision).isEqualTo(new Decision(reply, null, null));
    }
}
