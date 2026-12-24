package com.adventurebook.library;

import java.util.List;

/** What came of adding a book. */
sealed interface AddResult {

    record Added(LibraryBook book) implements AddResult {
    }

    /** @param book the book in the library that has the same content */
    record AlreadyThere(LibraryBook book) implements AddResult {
    }

    /** @param problems why the book cannot be played, in words meant for the user */
    record Refused(List<String> problems) implements AddResult {
    }
}
