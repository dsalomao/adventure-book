package com.adventurebook.domain;

import java.util.List;

/**
 * A book as it was written, valid or not. Invalid books are listed in the library too,
 * so validity is checked by {@link BookValidator} and not by this constructor.
 */
public record Book(String id, String title, String author, Difficulty difficulty, List<Section> sections) {

    public Book {
        sections = List.copyOf(sections);
    }

    /** Only call this with an id from a valid book. */
    public Section section(int sectionId) {
        return sections.stream()
                .filter(section -> section.id() == sectionId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Book " + id + " has no section " + sectionId));
    }
}
