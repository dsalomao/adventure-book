package com.adventurebook.game;

import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.domain.MoveResult.MoveMade;
import com.adventurebook.game.GameCommand.ChooseOption;
import com.adventurebook.game.GameCommand.SaveGame;
import com.adventurebook.game.GameCommand.StartGame;
import com.adventurebook.game.GameCommandHandler.Decision;
import com.adventurebook.game.GameEvent.GameSaved;
import com.adventurebook.game.GameEvent.GameStarted;
import com.adventurebook.game.GameEvent.OptionChosen;
import com.adventurebook.game.GameReply.Accepted;
import com.adventurebook.game.GameReply.Reason;
import com.adventurebook.game.GameReply.Rejected;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GameCommandHandlerTest {

    private static final UUID COMMAND_ID = UUID.randomUUID();
    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();

    private final GameCommandHandler handler = new GameCommandHandler(TestBooks.CATALOG);

    @Test
    void startsAGameAtTheBeginningOfTheBook() {
        Decision decision = handler.handle(null, new StartGame(COMMAND_ID, null, "good"));

        var game = new GameSession(COMMAND_ID.toString(), "good", 7, 10, 0, GameStatus.IN_PROGRESS);
        assertThat(decision.reply()).isEqualTo(new Accepted(game, null, null));
        assertThat(decision.stored()).isEqualTo(new StoredGame(game, COMMAND_ID, new Accepted(game, null, null)));
        assertThat(decision.event().commandId()).isEqualTo(COMMAND_ID);
        assertThat(decision.event().change()).isEqualTo(new GameStarted(game));
    }

    @Test
    void answersARetryWithTheFirstReplyAndChangesNothing() {
        var command = new StartGame(COMMAND_ID, null, "good");
        Decision first = handler.handle(null, command);

        Decision retry = handler.handle(first.stored(), command);

        assertThat(retry).isEqualTo(new Decision(first.reply(), null, null));
    }

    @Test
    void refusesToStartAGameThatHasMovedOn() {
        var command = new StartGame(COMMAND_ID, null, "good");
        StoredGame started = handler.handle(null, command).stored();
        var movedOn = new StoredGame(started.game(), UUID.randomUUID(), started.lastReply());

        assertRefused(handler.handle(movedOn, command), new Rejected(Reason.GAME_ALREADY_STARTED));
    }

    @Test
    void refusesABookThatDoesNotExist() {
        assertRefused(handler.handle(null, new StartGame(COMMAND_ID, null, "missing")),
                new Rejected(Reason.UNKNOWN_BOOK));
    }

    @Test
    void refusesABookThatIsNotPlayableAndSaysWhy() {
        assertRefused(handler.handle(null, new StartGame(COMMAND_ID, null, "broken")),
                new Rejected(Reason.BOOK_NOT_PLAYABLE, List.of("The file is empty")));
    }

    @Test
    void movesTheGameWhenAnOptionIsChosen() {
        StoredGame started = startedGame();
        var choice = choice(0, 0);

        Decision decision = handler.handle(started, choice);

        String gameId = COMMAND_ID.toString();
        var game = new GameSession(gameId, "good", 8, 7, 1, GameStatus.WON);
        var move = new MoveMade(gameId, 1, 0, 7, 8, 10, 7, "Ouch", GameStatus.WON);
        assertThat(decision.reply()).isEqualTo(new Accepted(game, move, null));
        assertThat(decision.stored()).isEqualTo(new StoredGame(game, choice.commandId(), new Accepted(game, move, null)));
        assertThat(decision.event().commandId()).isEqualTo(choice.commandId());
        assertThat(decision.event().change()).isEqualTo(new OptionChosen(move));
    }

    @Test
    void answersARetriedChoiceWithTheFirstReplyAndTakesNoHealthTwice() {
        var choice = choice(0, 0);
        Decision first = handler.handle(startedGame(), choice);

        assertThat(handler.handle(first.stored(), choice)).isEqualTo(new Decision(first.reply(), null, null));
    }

    @Test
    void refusesAChoiceForAnotherMove() {
        assertRefused(handler.handle(startedGame(), choice(0, 1)), new Rejected(Reason.WRONG_MOVE_NUMBER));
    }

    @Test
    void refusesAnOptionThatDoesNotExist() {
        assertRefused(handler.handle(startedGame(), choice(3, 0)), new Rejected(Reason.UNKNOWN_OPTION));
    }

    @Test
    void refusesAnotherChoiceWhenTheGameIsOver() {
        StoredGame over = handler.handle(startedGame(), choice(0, 0)).stored();

        assertRefused(handler.handle(over, choice(0, 1)), new Rejected(Reason.GAME_OVER));
    }

    @Test
    void refusesAChoiceInAGameThatDoesNotExist() {
        assertRefused(handler.handle(null, choice(0, 0)), new Rejected(Reason.UNKNOWN_GAME));
    }

    @Test
    void refusesAChoiceWhenTheBookIsGoneOrNoLongerPlayable() {
        assertRefused(handler.handle(gameOf("missing"), choice(0, 0)), new Rejected(Reason.UNKNOWN_BOOK));
        assertRefused(handler.handle(gameOf("broken"), choice(0, 0)),
                new Rejected(Reason.BOOK_NOT_PLAYABLE, List.of("The file is empty")));
    }

    @Test
    void recordsThePlayerInTheGameAndInEachEvent() {
        Decision started = handler.handle(null, new StartGame(COMMAND_ID, PLAYER, "good"));
        Decision moved = handler.handle(started.stored(), choice(PLAYER, 0, 0));

        assertThat(started.event().playerId()).isEqualTo(PLAYER);
        assertThat(moved.event().playerId()).isEqualTo(PLAYER);
        assertThat(moved.stored().playerId()).isEqualTo(PLAYER);
    }

    @Test
    void refusesEveryCommandForAGameOfAnotherPlayer() {
        var start = new StartGame(COMMAND_ID, PLAYER, "good");
        StoredGame game = handler.handle(null, start).stored();
        var refused = new Rejected(Reason.NOT_YOUR_GAME);

        assertRefused(handler.handle(game, choice(STRANGER, 0, 0)), refused);
        assertRefused(handler.handle(game, choice(null, 0, 0)), refused);
        assertRefused(handler.handle(game, new SaveGame(UUID.randomUUID(), STRANGER, COMMAND_ID.toString())), refused);
        // Knowing the id of the last command must not give away its reply.
        assertRefused(handler.handle(game, new StartGame(COMMAND_ID, STRANGER, "good")), refused);
    }

    @Test
    void aGuestsGameBecomesThePlayersWithAChoice() {
        assertThat(handler.handle(startedGame(), choice(PLAYER, 0, 0)).stored().playerId()).isEqualTo(PLAYER);
    }

    @Test
    void savingAGuestsGameMakesItThePlayersAndChangesNothingElse() {
        StoredGame guests = handler.handle(startedGame(), choice(0, 0)).stored();
        var save = new SaveGame(UUID.randomUUID(), PLAYER, COMMAND_ID.toString());

        Decision decision = handler.handle(guests, save);

        // The last move stays, so that the game still shows what it did to the player.
        var reply = new Accepted(guests.game(), guests.lastReply().move(), PLAYER);
        assertThat(reply.move()).isNotNull();
        assertThat(decision.reply()).isEqualTo(reply);
        assertThat(decision.stored()).isEqualTo(new StoredGame(guests.game(), save.commandId(), reply));
        assertThat(decision.event().playerId()).isEqualTo(PLAYER);
        assertThat(decision.event().change()).isEqualTo(new GameSaved(1));
    }

    @Test
    void refusesToSaveAGameThatDoesNotExistOrWhoseBookIsNotPlayable() {
        var save = new SaveGame(UUID.randomUUID(), PLAYER, COMMAND_ID.toString());

        assertRefused(handler.handle(null, save), new Rejected(Reason.UNKNOWN_GAME));
        assertRefused(handler.handle(gameOf("missing"), save), new Rejected(Reason.UNKNOWN_BOOK));
        assertRefused(handler.handle(gameOf("broken"), save),
                new Rejected(Reason.BOOK_NOT_PLAYABLE, List.of("The file is empty")));
    }

    private StoredGame startedGame() {
        return handler.handle(null, new StartGame(COMMAND_ID, null, "good")).stored();
    }

    private static StoredGame gameOf(String bookId) {
        var game = new GameSession(COMMAND_ID.toString(), bookId, 7, 10, 0, GameStatus.IN_PROGRESS);
        return new StoredGame(game, COMMAND_ID, new Accepted(game, null, null));
    }

    private static ChooseOption choice(int optionIndex, int moveNumber) {
        return choice(null, optionIndex, moveNumber);
    }

    private static ChooseOption choice(UUID playerId, int optionIndex, int moveNumber) {
        return new ChooseOption(UUID.randomUUID(), playerId, COMMAND_ID.toString(), optionIndex, moveNumber);
    }

    private static void assertRefused(Decision decision, Rejected reply) {
        assertThat(decision).isEqualTo(new Decision(reply, null, null));
    }
}
