package com.adventurebook.library;

import org.junit.jupiter.api.Test;
import org.springframework.test.json.JsonContent;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LibraryControllerTest {

    @Test
    void describesAPlayableBookWithoutItsStory() {
        LibraryBook book = new BookReader().read("test", """
                {
                  "title": "Test", "author": "Author", "difficulty": "EASY",
                  "description": "About", "genre": "Mystery", "duration": "5 min", "tags": ["Storm"],
                  "sections": [
                    { "id": 1, "text": "Start", "type": "BEGIN", "options": [{ "description": "Go", "gotoId": 2 }] },
                    { "id": 2, "text": "Done", "type": "END" }
                  ]
                }
                """.getBytes(StandardCharsets.UTF_8));

        assertThat(responseFor(book)).isStrictlyEqualTo("""
                [{
                  "id": "test", "title": "Test", "author": "Author", "difficulty": "EASY",
                  "description": "About", "genre": "Mystery", "duration": "5 min", "tags": ["Storm"],
                  "sectionCount": 2, "playable": true, "problems": []
                }]
                """);
    }

    @Test
    void describesABookWhoseFileCannotBeRead() {
        LibraryBook book = LibraryBook.unreadable("broken", "Broken", "The file is empty");

        assertThat(responseFor(book)).isStrictlyEqualTo("""
                [{
                  "id": "broken", "title": "Broken", "author": null, "difficulty": null,
                  "description": null, "genre": null, "duration": null, "tags": [],
                  "sectionCount": null, "playable": false, "problems": ["The file is empty"]
                }]
                """);
    }

    private static JsonContent responseFor(LibraryBook book) {
        MockMvcTester mvc = MockMvcTester.of(new LibraryController(() -> List.of(book)));
        var response = mvc.get().uri("/api/books").exchange();
        assertThat(response).hasStatusOk();
        return assertThat(response).bodyJson().actual();
    }
}
