package com.adventurebook.library;

import java.util.List;

/**
 * What the library shows about a book besides its story. The supplied books have none of this,
 * so every text can be null.
 */
public record BookDetails(String description, String genre, String duration, List<String> tags) {

    public static final BookDetails NONE = new BookDetails(null, null, null, List.of());

    public BookDetails {
        tags = tags == null ? List.of() : List.copyOf(tags);
    }
}
