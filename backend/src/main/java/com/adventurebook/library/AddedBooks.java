package com.adventurebook.library;

import java.util.List;
import java.util.Optional;

/** The books that users added, wherever they are stored. */
public interface AddedBooks {

    /** @throws BooksUnavailableException when the books cannot be read now */
    List<LibraryBook> findAll();

    /** @throws BooksUnavailableException when it is not known now whether the book exists */
    Optional<LibraryBook> findById(String id);

    /**
     * Stores a book and returns once {@link #findAll} lists it. Storing the same book again under
     * the same id changes nothing.
     *
     * @throws BooksUnavailableException when it is not known whether the book was stored
     */
    void add(String id, byte[] json);
}
