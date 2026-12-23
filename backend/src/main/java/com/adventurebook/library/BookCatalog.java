package com.adventurebook.library;

import java.util.List;
import java.util.Optional;

/** The books the application knows, wherever they are stored. */
public interface BookCatalog {

    /** Every book, playable ones first and then by title. */
    List<LibraryBook> findAll();

    default Optional<LibraryBook> findById(String id) {
        return findAll().stream().filter(book -> book.id().equals(id)).findFirst();
    }
}
