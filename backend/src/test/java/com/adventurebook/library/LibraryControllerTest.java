package com.adventurebook.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class LibraryControllerTest {

    private static final String BOOK = """
            {
              "title": "Test", "author": "Author", "difficulty": "EASY",
              "description": "About", "genre": "Mystery", "duration": "5 min", "tags": ["Storm"],
              "sections": [
                { "id": 1, "text": "Start", "type": "BEGIN", "options": [{ "description": "Go", "gotoId": 2 }] },
                { "id": 2, "text": "Done", "type": "END" }
              ]
            }
            """;

    private final List<LibraryBook> files = new ArrayList<>();
    private final InMemoryAddedBooks added = new InMemoryAddedBooks();
    private final MockMvcTester mvc = MockMvcTester.of(new LibraryController(new Library(() -> files, added)));

    @Test
    void describesAPlayableBookWithoutItsStory() {
        files.add(new BookReader().read("test", bytes(BOOK)));

        assertThat(list()).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{
                  "id": "test", "title": "Test", "author": "Author", "difficulty": "EASY",
                  "description": "About", "genre": "Mystery", "duration": "5 min", "tags": ["Storm"],
                  "sectionCount": 2, "playable": true, "problems": []
                }]
                """);
    }

    @Test
    void describesABookWhoseFileCannotBeRead() {
        files.add(LibraryBook.unreadable("broken", "Broken", "The file is empty"));

        assertThat(list()).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{
                  "id": "broken", "title": "Broken", "author": null, "difficulty": null,
                  "description": null, "genre": null, "duration": null, "tags": [],
                  "sectionCount": null, "playable": false, "problems": ["The file is empty"]
                }]
                """);
    }

    @Test
    void anAddedBookIsAnsweredWithoutItsStoryAndListedWithTheOthers() {
        files.add(new BookReader().read("zebra", bytes(BOOK.replace("\"Test\"", "\"Zebra\""))));
        files.add(LibraryBook.unreadable("broken", "Broken", "The file is empty"));

        var response = add(BOOK);

        assertThat(response).hasStatus(HttpStatus.CREATED).bodyText().doesNotContain("Start", "Done", "Go");
        assertThat(response).bodyJson().extractingPath("$.sectionCount").isEqualTo(2);
        assertThat(list()).bodyJson().extractingPath("$[*].title")
                .isEqualTo(List.of("Test", "Zebra", "Broken"));
    }

    @Test
    void theSameBookIsNotAddedTwiceEvenWhenItsFileIsLaidOutDifferently() {
        add(BOOK);

        assertThat(add(BOOK)).hasStatusOk();
        assertThat(add(BOOK.replace("\n", ""))).hasStatusOk();
        assertThat(added.books).hasSize(1);
    }

    @Test
    void aBookThatComesWithTheApplicationIsNotAddedAgain() {
        files.add(new BookReader().read("test", bytes(BOOK)));

        assertThat(add(BOOK)).hasStatusOk().bodyJson().extractingPath("$.id").isEqualTo("test");
        assertThat(added.books).isEmpty();
    }

    @Test
    void aChangedBookWithTheSameTitleIsAnotherBook() {
        add(BOOK);

        assertThat(add(BOOK.replace("Start", "Begin"))).hasStatus(HttpStatus.CREATED);
        assertThat(added.books).hasSize(2);
    }

    @Test
    void refusesABookThatCannotBePlayedAndGivesEveryProblem() {
        var response = add(BOOK.replace("\"gotoId\": 2", "\"gotoId\": 9").replace("\"END\"", "\"NODE\""));

        assertThat(response).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson().extractingPath("$.problems").isEqualTo(List.of(
                        "The book has no ending",
                        "Section 1 leads to section 9, which does not exist",
                        "Section 2 is not an ending but has no options"));
        assertThat(added.books).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            ``          | The file is empty
            not a book  | The file is not valid JSON
            {}          | The file has a missing or wrong value at title
            """)
    void saysWhyAFileIsNotABook(String file, String problem) {
        assertThat(add(file)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson().extractingPath("$.problems").isEqualTo(List.of(problem));
    }

    @Test
    void refusesOnlyAFileAboveTheSizeLimit() {
        String largest = BOOK + " ".repeat(LibraryController.MAX_BOOK_BYTES - BOOK.length());

        assertThat(add(largest + " ")).hasStatus(HttpStatus.CONTENT_TOO_LARGE)
                .bodyJson().extractingPath("$.detail").isEqualTo("The file is larger than 512 KB");
        assertThat(add(largest)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void answers503WhileTheAddedBooksAreNotAvailable() {
        added.available = false;

        assertThat(list()).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(add(BOOK)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private MvcTestResult list() {
        return mvc.get().uri("/api/books").exchange();
    }

    private MvcTestResult add(String json) {
        return mvc.post().uri("/api/books").contentType(MediaType.APPLICATION_JSON).content(bytes(json)).exchange();
    }

    private static byte[] bytes(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }

    private static class InMemoryAddedBooks implements AddedBooks {

        private final Map<String, LibraryBook> books = new LinkedHashMap<>();
        private boolean available = true;

        @Override
        public List<LibraryBook> findAll() {
            if (!available) {
                throw new BooksUnavailableException("Not available", null);
            }
            return List.copyOf(books.values());
        }

        @Override
        public Optional<LibraryBook> findById(String id) {
            return Optional.ofNullable(books.get(id));
        }

        @Override
        public void add(String id, byte[] json) {
            books.put(id, new BookReader().read(id, json));
        }
    }
}
