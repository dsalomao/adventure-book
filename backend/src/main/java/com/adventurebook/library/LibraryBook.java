package com.adventurebook.library;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.BookValidator;
import com.adventurebook.domain.Violation;

import java.util.List;
import java.util.Objects;

/**
 * A book in the library, playable or not.
 *
 * @param book     null when the file could not be read
 * @param problems why the book cannot be played, in words meant for the user
 */
public record LibraryBook(String id, String title, Book book, BookDetails details, List<String> problems) {

    static LibraryBook of(Book book, BookDetails details) {
        List<String> problems = BookValidator.validate(book).stream().map(Violation::message).toList();
        return new LibraryBook(book.id(), book.title(), book, details, problems);
    }

    static LibraryBook unreadable(String id, String title, String problem) {
        return new LibraryBook(id, title, null, BookDetails.NONE, List.of(problem));
    }

    public boolean playable() {
        return problems.isEmpty();
    }

    /** Whether players would see the same book. Ids and the layout of the files do not count. */
    boolean hasSameContentAs(LibraryBook other) {
        return book != null && other.book != null
                && book.title().equals(other.book.title())
                && Objects.equals(book.author(), other.book.author())
                && book.difficulty() == other.book.difficulty()
                && book.sections().equals(other.book.sections())
                && details.equals(other.details);
    }
}
