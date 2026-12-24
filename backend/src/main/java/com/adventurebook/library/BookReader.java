package com.adventurebook.library;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.Consequence;
import com.adventurebook.domain.Difficulty;
import com.adventurebook.domain.Option;
import com.adventurebook.domain.Section;
import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Turns the JSON of a book into a {@link LibraryBook}. A book that breaks the validity rules can
 * still be read. Only JSON that does not describe a book is refused.
 */
public final class BookReader {

    /**
     * The supplied books write some numbers as strings, and Jackson reads "500" as 500 by default.
     * It would also read 1.5 as 1, which could lead to the wrong section.
     */
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build();

    private record BookFile(
            String title,
            String author,
            Difficulty difficulty,
            String description,
            String genre,
            String duration,
            List<String> tags,
            List<Section> sections) {

        BookFile {
            // Refuses a null inside a list while Jackson can still report it.
            tags = tags == null ? List.of() : List.copyOf(tags);
            sections = sections == null ? null : List.copyOf(sections);
        }
    }

    /**
     * Reads a book that is already in the library. One bad book must not hide the others, so one that
     * cannot be read is listed with its problem.
     *
     * @param fallbackTitle the title to list when the book cannot be read
     */
    public LibraryBook readForListing(String id, String fallbackTitle, byte[] json) {
        try {
            return read(id, json);
        } catch (UnreadableBookException e) {
            return LibraryBook.unreadable(id, fallbackTitle, e.getMessage());
        }
    }

    public LibraryBook read(String id, byte[] json) {
        if (json.length == 0) {
            throw new UnreadableBookException("The file is empty");
        }
        BookFile file = parse(json);
        if (file == null) {
            throw new UnreadableBookException("The file does not contain a book");
        }
        requireComplete(file);
        return LibraryBook.of(
                new Book(id, file.title(), file.author(), file.difficulty(), file.sections()),
                new BookDetails(file.description(), file.genre(), file.duration(), file.tags()));
    }

    private static BookFile parse(byte[] json) {
        try {
            return MAPPER.readValue(json, BookFile.class);
        } catch (StreamReadException e) {
            throw new UnreadableBookException("The file is not valid JSON", e);
        } catch (JacksonException e) {
            throw new UnreadableBookException("The file has a missing or wrong value at " + pathOf(e), e);
        }
    }

    /**
     * Jackson leaves a missing text or type null, which would only fail later, in the middle of a game.
     * An empty text would show the player a book, a section or a choice without words.
     */
    private static void requireComplete(BookFile file) {
        require(file.title(), "title");
        require(file.difficulty(), "difficulty");
        require(file.sections(), "sections");
        for (Section section : file.sections()) {
            String path = "section " + section.id();
            require(section.type(), path + ", type");
            require(section.text(), path + ", text");
            for (Option option : section.options()) {
                require(option.description(), path + ", option description");
                Consequence consequence = option.consequence();
                if (consequence != null) {
                    require(consequence.type(), path + ", consequence type");
                }
            }
        }
    }

    private static void require(Object value, String path) {
        if (value == null || value instanceof String text && text.isBlank()) {
            throw new UnreadableBookException("The file has a missing or wrong value at " + path);
        }
    }

    /** Writes the place of the error like "sections[2].id". */
    private static String pathOf(JacksonException e) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference step : e.getPath()) {
            if (step.getPropertyName() == null) {
                path.append('[').append(step.getIndex()).append(']');
            } else {
                path.append(path.isEmpty() ? "" : ".").append(step.getPropertyName());
            }
        }
        return path.isEmpty() ? "the top level" : path.toString();
    }
}
