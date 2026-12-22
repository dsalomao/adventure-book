package com.adventurebook.domain;

import com.adventurebook.domain.MoveResult.MoveMade;
import com.adventurebook.domain.MoveResult.Reason;
import com.adventurebook.domain.MoveResult.Rejected;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameSessionTest {

    private static final Book PRISONER = SuppliedBooks.loadRepaired("the-prisoner");
    private static final Book CRYSTAL_CAVERNS = SuppliedBooks.loadRepaired("crystal-caverns");

    // The options of The Prisoner, by position in their section
    private static final int TRY_DOOR = 0;
    private static final int LOOK_UNDER_BED = 1;
    private static final int GATHER_THOUGHTS = 0;
    private static final int SCAN_WITH_HANDS = 0;
    private static final int USE_KEY = 0;

    @Test
    void startsAtTheBeginningWithTenHealth() {
        assertThat(GameSession.start("game", PRISONER))
                .isEqualTo(new GameSession("game", "the-prisoner", 1, 10, 0, GameStatus.IN_PROGRESS));
    }

    @Test
    void refusesToStartAnInvalidBook() {
        Book invalid = SuppliedBooks.load("the-prisoner");

        assertThatThrownBy(() -> GameSession.start("game", invalid))
                .isInstanceOfSatisfying(InvalidBookException.class,
                        e -> assertThat(e.violations()).hasSize(1));
    }

    @Test
    void movesToTheNextSectionWithoutConsequence() {
        GameSession game = GameSession.start("game", PRISONER);

        assertThat(game.choose(PRISONER, TRY_DOOR, 0))
                .isEqualTo(new MoveMade("game", 1, TRY_DOOR, 1, 500, 10, 10, null, GameStatus.IN_PROGRESS));
    }

    @Test
    void appliesTheConsequenceOfTheOption() {
        GameSession game = play(PRISONER, TRY_DOOR);

        assertThat(game.choose(PRISONER, GATHER_THOUGHTS, 1))
                .isEqualTo(new MoveMade("game", 2, GATHER_THOUGHTS, 500, 1, 10, 7,
                        "You're getting a little more crazier...", GameStatus.IN_PROGRESS));
    }

    @Test
    void winsWhenAnEndingIsReachedAlive() {
        GameSession game = play(PRISONER, TRY_DOOR, GATHER_THOUGHTS, LOOK_UNDER_BED, SCAN_WITH_HANDS, USE_KEY);

        assertThat(game).isEqualTo(new GameSession("game", "the-prisoner", 1000, 1, 5, GameStatus.WON));
    }

    @Test
    void losesWhenHealthReachesZeroAndStaysInTheSection() {
        GameSession game = play(PRISONER,
                TRY_DOOR, GATHER_THOUGHTS, TRY_DOOR, GATHER_THOUGHTS, LOOK_UNDER_BED, SCAN_WITH_HANDS);

        assertThat(game).isEqualTo(new GameSession("game", "the-prisoner", 20, 0, 6, GameStatus.LOST));
    }

    @Test
    void losesWhenDyingOnTheWayToAnEnding() {
        int crossBridge = 0;
        int jump = 1;
        int continueDeeper = 0;
        int swim = 1;

        GameSession game = play(CRYSTAL_CAVERNS, crossBridge, jump, continueDeeper, swim);

        assertThat(game).isEqualTo(new GameSession("game", "crystal-caverns", 600, 0, 4, GameStatus.LOST));
    }

    @ParameterizedTest(name = "{0} {1} at {2} health gives {3}")
    @CsvSource({
            "GAIN_HEALTH, 3, 5, 8",
            "GAIN_HEALTH, 3, 9, 10",
            "GAIN_HEALTH, 2147483647, 9, 10",
            "LOSE_HEALTH, 5, 5, 0",
            "LOSE_HEALTH, 2147483647, 5, 0",
            "LOSE_HEALTH, 0, 5, 5"
    })
    void keepsHealthBetweenZeroAndTen(ConsequenceType type, int value, int before, int after) {
        Option option = new Option("Go", 2, new Consequence(type, value, "Something happens"));
        Book book = new Book("test", "Test", "Author", Difficulty.EASY, List.of(
                new Section(1, "Begin", SectionType.BEGIN, List.of(option)),
                new Section(2, "End", SectionType.END, List.of())));
        GameSession game = new GameSession("game", "test", 1, before, 0, GameStatus.IN_PROGRESS);

        assertThat(game.choose(book, 0, 0))
                .isInstanceOfSatisfying(MoveMade.class, move -> assertThat(move.healthAfter()).isEqualTo(after));
    }

    @Test
    void rejectsTheSecondClickOfADoubleClick() {
        GameSession afterFirstClick = play(PRISONER, TRY_DOOR);

        assertThat(afterFirstClick.choose(PRISONER, TRY_DOOR, 0))
                .isEqualTo(new Rejected(Reason.WRONG_MOVE_NUMBER));
    }

    @Test
    void rejectsAnOldClickAfterTheStoryLoopsBackToTheSameSection() {
        GameSession backAtTheStart = play(PRISONER, TRY_DOOR, GATHER_THOUGHTS);

        assertThat(backAtTheStart.sectionId()).isEqualTo(1);
        assertThat(backAtTheStart.choose(PRISONER, TRY_DOOR, 0))
                .isEqualTo(new Rejected(Reason.WRONG_MOVE_NUMBER));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 2})
    void rejectsAnOptionThatDoesNotExist(int optionIndex) {
        GameSession game = GameSession.start("game", PRISONER);

        assertThat(game.choose(PRISONER, optionIndex, 0)).isEqualTo(new Rejected(Reason.UNKNOWN_OPTION));
    }

    @Test
    void rejectsAnyMoveAfterTheGameEnded() {
        GameSession won = play(PRISONER, LOOK_UNDER_BED, SCAN_WITH_HANDS, USE_KEY);

        assertThat(won.choose(PRISONER, 0, won.moveNumber())).isEqualTo(new Rejected(Reason.GAME_OVER));
    }

    @Test
    void refusesToApplyTheSameMoveTwice() {
        GameSession game = GameSession.start("game", PRISONER);
        MoveMade move = (MoveMade) game.choose(PRISONER, TRY_DOOR, 0);
        GameSession afterMove = game.apply(move);

        assertThatThrownBy(() -> afterMove.apply(move)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesToPlayWithAnotherBook() {
        GameSession game = GameSession.start("game", PRISONER);

        assertThatThrownBy(() -> game.choose(CRYSTAL_CAVERNS, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Plays the options in order. Every one of them must be accepted. */
    private static GameSession play(Book book, int... optionIndexes) {
        GameSession game = GameSession.start("game", book);
        for (int optionIndex : optionIndexes) {
            game = game.apply((MoveMade) game.choose(book, optionIndex, game.moveNumber()));
        }
        return game;
    }
}
