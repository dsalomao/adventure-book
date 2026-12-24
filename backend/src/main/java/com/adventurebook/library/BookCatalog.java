package com.adventurebook.library;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The books the application knows, wherever they are stored. */
public interface BookCatalog {

    /** Playable books first, and then by title. */
    Comparator<LibraryBook> LISTING_ORDER =
            Comparator.comparing(LibraryBook::playable).reversed().thenComparing(LibraryBook::title);

    /** Every book, in {@link #LISTING_ORDER}. */
    List<LibraryBook> findAll();

    default Optional<LibraryBook> findById(String id) {
        return findAll().stream().filter(book -> book.id().equals(id)).findFirst();
    }
}
