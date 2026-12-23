package com.adventurebook.library;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.Difficulty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/books")
class LibraryController {

    private final BookCatalog catalog;

    LibraryController(BookCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    List<BookSummary> books() {
        return catalog.findAll().stream().map(BookSummary::of).toList();
    }

    /** What a library card shows. The sections stay on the server, so the story is not given away. */
    record BookSummary(
            String id,
            String title,
            String author,
            Difficulty difficulty,
            String description,
            String genre,
            String duration,
            List<String> tags,
            Integer sectionCount,
            boolean playable,
            List<String> problems) {

        static BookSummary of(LibraryBook libraryBook) {
            Book book = libraryBook.book();
            BookDetails details = libraryBook.details();
            return new BookSummary(
                    libraryBook.id(),
                    libraryBook.title(),
                    book == null ? null : book.author(),
                    book == null ? null : book.difficulty(),
                    details.description(),
                    details.genre(),
                    details.duration(),
                    details.tags(),
                    book == null ? null : book.sections().size(),
                    libraryBook.playable(),
                    libraryBook.problems());
        }
    }
}
