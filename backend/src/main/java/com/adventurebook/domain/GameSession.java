package com.adventurebook.domain;

import com.adventurebook.domain.MoveResult.MoveMade;
import com.adventurebook.domain.MoveResult.Reason;
import com.adventurebook.domain.MoveResult.Rejected;

import java.util.List;

/**
 * The state of one game. It is immutable: {@link #choose} decides what happens,
 * and {@link #apply} returns the state after it.
 *
 * @param moveNumber how many moves were accepted so far. The client sends back the number it
 *                   last saw, so the second click of a double click is refused.
 */
public record GameSession(
        String id,
        String bookId,
        int sectionId,
        int health,
        int moveNumber,
        GameStatus status) {

    public static final int STARTING_HEALTH = 10;

    /** Assumption: the brief gives no maximum, so healing stops at the starting health. */
    public static final int MAX_HEALTH = STARTING_HEALTH;

    public static GameSession start(String gameId, Book book) {
        List<Violation> violations = BookValidator.validate(book);
        if (!violations.isEmpty()) {
            throw new InvalidBookException(book.id(), violations);
        }
        Section beginning = book.sections().stream()
                .filter(section -> section.type() == SectionType.BEGIN)
                .findFirst()
                .orElseThrow();
        return new GameSession(gameId, book.id(), beginning.id(), STARTING_HEALTH, 0, GameStatus.IN_PROGRESS);
    }

    /**
     * Decides what happens when the player picks an option. This does not change the session.
     *
     * @param optionIndex        position of the option in the current section, starting at 0
     * @param expectedMoveNumber the move number the player saw when choosing
     */
    public MoveResult choose(Book book, int optionIndex, int expectedMoveNumber) {
        if (!book.id().equals(bookId)) {
            throw new IllegalArgumentException("Game " + id + " is played with book " + bookId + ", not " + book.id());
        }
        if (status != GameStatus.IN_PROGRESS) {
            return new Rejected(Reason.GAME_OVER);
        }
        if (expectedMoveNumber != moveNumber) {
            return new Rejected(Reason.WRONG_MOVE_NUMBER);
        }
        List<Option> options = book.section(sectionId).options();
        if (optionIndex < 0 || optionIndex >= options.size()) {
            return new Rejected(Reason.UNKNOWN_OPTION);
        }

        // The consequence comes first: a player who dies never reaches the next section.
        Option option = options.get(optionIndex);
        Consequence consequence = option.consequence();
        int newHealth = consequence == null ? health : healthAfter(consequence);
        boolean dead = newHealth == 0;
        int newSectionId = dead ? sectionId : option.gotoId();

        return new MoveMade(
                id,
                moveNumber + 1,
                optionIndex,
                sectionId,
                newSectionId,
                health,
                newHealth,
                consequence == null ? null : consequence.text(),
                statusAfter(dead, book.section(newSectionId)));
    }

    /** Returns the session after an accepted move. Applying a game's moves in order rebuilds it. */
    public GameSession apply(MoveMade move) {
        if (!move.gameId().equals(id) || move.moveNumber() != moveNumber + 1) {
            throw new IllegalArgumentException("Move " + move.moveNumber() + " of game " + move.gameId()
                    + " does not follow move " + moveNumber + " of game " + id);
        }
        return new GameSession(id, bookId, move.toSectionId(), move.healthAfter(), move.moveNumber(), move.status());
    }

    private int healthAfter(Consequence consequence) {
        long change = switch (consequence.type()) {
            case LOSE_HEALTH -> -(long) consequence.value();
            case GAIN_HEALTH -> consequence.value();
        };
        return Math.clamp(health + change, 0, MAX_HEALTH);
    }

    /** Assumption: every ending reached alive is a win, because books do not mark bad endings. */
    private static GameStatus statusAfter(boolean dead, Section section) {
        if (dead) {
            return GameStatus.LOST;
        }
        return section.isEnding() ? GameStatus.WON : GameStatus.IN_PROGRESS;
    }
}
