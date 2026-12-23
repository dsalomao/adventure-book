package com.adventurebook.library;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** Reads the book files packaged with the application once, at startup. */
@Component
class FileBookCatalog implements BookCatalog {

    private static final Logger LOG = LoggerFactory.getLogger(FileBookCatalog.class);
    private static final String FILES = "classpath:books/*.json";

    private final BookReader reader = new BookReader();
    private final List<LibraryBook> books;

    FileBookCatalog() throws IOException {
        books = Arrays.stream(new PathMatchingResourcePatternResolver().getResources(FILES))
                .map(this::load)
                .sorted(Comparator.comparing(LibraryBook::playable).reversed()
                        .thenComparing(LibraryBook::title))
                .toList();
    }

    @Override
    public List<LibraryBook> findAll() {
        return books;
    }

    /** One bad file must not hide the other books, so it is listed with its problem instead. */
    private LibraryBook load(Resource file) {
        String id = file.getFilename().replace(".json", "");
        LibraryBook book;
        try {
            book = reader.read(id, file.getContentAsByteArray());
        } catch (UnreadableBookException e) {
            book = LibraryBook.unreadable(id, titleFrom(id), e.getMessage());
        } catch (IOException e) {
            LOG.error("Cannot open book file {}", file, e);
            book = LibraryBook.unreadable(id, titleFrom(id), "The file could not be opened");
        }
        if (!book.playable()) {
            LOG.warn("Book {} cannot be played: {}", id, book.problems());
        }
        return book;
    }

    /** Turns "dragon-quest" into "Dragon Quest", for a file whose title cannot be read. */
    private static String titleFrom(String id) {
        return Arrays.stream(id.split("-"))
                .filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }
}
