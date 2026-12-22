package com.adventurebook.domain;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Reads the books supplied with the exercise, for tests only. */
final class SuppliedBooks {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private SuppliedBooks() {
    }

    static Book load(String name) {
        try (InputStream file = SuppliedBooks.class.getResourceAsStream("/books/" + name + ".json")) {
            JsonNode book = MAPPER.readTree(file);
            List<Section> sections = new ArrayList<>();
            for (JsonNode section : book.path("sections")) {
                sections.add(section(section));
            }
            return new Book(name, book.path("title").asString(), book.path("author").asString(),
                    Difficulty.valueOf(book.path("difficulty").asString()), sections);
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

    private static Section section(JsonNode section) {
        List<Option> options = new ArrayList<>();
        for (JsonNode option : section.path("options")) {
            options.add(new Option(option.path("description").asString(), number(option.path("gotoId")),
                    consequence(option.path("consequence"))));
        }
        return new Section(number(section.path("id")), section.path("text").asString(),
                SectionType.valueOf(section.path("type").asString()), options);
    }

    private static Consequence consequence(JsonNode consequence) {
        if (consequence.isMissingNode()) {
            return null;
        }
        return new Consequence(ConsequenceType.valueOf(consequence.path("type").asString()),
                number(consequence.path("value")), consequence.path("text").asString());
    }

    /** The files write some numbers as strings: "500" and 500 are the same id. */
    private static int number(JsonNode node) {
        return Integer.parseInt(node.asString());
    }
}
