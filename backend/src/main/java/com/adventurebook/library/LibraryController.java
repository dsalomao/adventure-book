package com.adventurebook.library;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.Difficulty;
import com.adventurebook.library.AddResult.Added;
import com.adventurebook.library.AddResult.AlreadyThere;
import com.adventurebook.library.AddResult.Refused;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

@RestController
@RequestMapping("/api/books")
class LibraryController {

    private static final Logger LOG = LoggerFactory.getLogger(LibraryController.class);

    /** Many times the size of the supplied books, and well below the 1 MB that Kafka accepts. */
    static final int MAX_BOOK_BYTES = 512 * 1024;

    private final Library library;

    LibraryController(Library library) {
        this.library = library;
    }

    @GetMapping
    List<BookSummary> books() {
        return library.findAll().stream().map(BookSummary::of).toList();
    }

    /** Takes the file as it is, so that a mistake in it is explained and not just a bad request. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<?> add(InputStream body) throws IOException {
        byte[] json = body.readNBytes(MAX_BOOK_BYTES + 1);
        if (json.length > MAX_BOOK_BYTES) {
            return problem(HttpStatus.CONTENT_TOO_LARGE,
                    "The file is larger than " + MAX_BOOK_BYTES / 1024 + " KB");
        }
        return switch (library.add(json)) {
            case Added added -> ResponseEntity.status(HttpStatus.CREATED).body(BookSummary.of(added.book()));
            case AlreadyThere there -> ResponseEntity.ok(BookSummary.of(there.book()));
            case Refused refused -> {
                var response = problem(HttpStatus.UNPROCESSABLE_CONTENT, "This book cannot be played");
                response.getBody().setProperty("problems", refused.problems());
                yield response;
            }
        };
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> unavailable(BooksUnavailableException e) {
        LOG.warn(e.getMessage(), e.getCause());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "The library is not available now. Try again.");
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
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
