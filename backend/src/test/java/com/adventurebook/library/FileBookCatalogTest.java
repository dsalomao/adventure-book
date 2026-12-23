package com.adventurebook.library;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.GameSession;
import com.adventurebook.domain.GameStatus;
import com.adventurebook.domain.MoveResult.MoveMade;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class FileBookCatalogTest {

    private static List<LibraryBook> books;

    @BeforeAll
    static void loadBooks() throws IOException {
        books = new FileBookCatalog().findAll();
    }

    @Test
    void listsEveryBookWithPlayableOnesFirst() {
        assertThat(books).extracting(LibraryBook::title, LibraryBook::playable).containsExactly(
                tuple("The Lamp at Gull Rock", true),
                tuple("Dragon Quest", false),
                tuple("Pirates of the Jade Sea", false),
                tuple("The Crystal Caverns", false),
                tuple("The Prisoner", false));
    }

    @Test
    void listsTheEmptyFileUnderItsFileName() {
        assertThat(books.get(1))
                .isEqualTo(LibraryBook.unreadable("dragon-quest", "Dragon Quest", "The file is empty"));
    }

    @Test
    void theDemoBookCanBeWonAndLost() {
        Book demo = books.getFirst().book();

        // Cottage, logbook, hoist, storm bell
        assertThat(play(demo, 1, 1, 0, 1)).isEqualTo(GameStatus.WON);
        // Tower, jump the gap, turn the lens by hand
        assertThat(play(demo, 0, 0, 0)).isEqualTo(GameStatus.LOST);
    }

    private static GameStatus play(Book book, int... optionIndexes) {
        GameSession game = GameSession.start("game", book);
        for (int optionIndex : optionIndexes) {
            game = game.apply((MoveMade) game.choose(book, optionIndex, game.moveNumber()));
        }
        return game.status();
    }
}
