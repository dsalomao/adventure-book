package com.adventurebook.library;

import java.util.List;

/** The books the application knows, wherever they are stored. */
public interface BookCatalog {

    /** Every book, playable ones first and then by title. */
    List<LibraryBook> findAll();
}
