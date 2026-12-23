package com.adventurebook.domain;

import com.adventurebook.library.BookReader;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** The books supplied with the exercise, as the library reads them. */
final class SuppliedBooks {

    private SuppliedBooks() {
    }

    static Book load(String name) {
        try (InputStream file = SuppliedBooks.class.getResourceAsStream("/books/" + name + ".json")) {
            return new BookReader().read(name, file.readAllBytes()).book();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read book " + name, e);
        }
    }

    /** The supplied books are invalid because of section 666. Making it an ending repairs them. */
    static Book loadRepaired(String name) {
        Book book = load(name);
        List<Section> sections = book.sections().stream()
                .map(section -> section.id() == 666
                        ? new Section(section.id(), section.text(), SectionType.END, List.of())
                        : section)
                .toList();
        return new Book(book.id(), book.title(), book.author(), book.difficulty(), sections);
    }
}
