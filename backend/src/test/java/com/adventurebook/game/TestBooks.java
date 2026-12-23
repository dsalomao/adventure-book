package com.adventurebook.game;

import com.adventurebook.library.BookCatalog;
import com.adventurebook.library.BookDetails;
import com.adventurebook.library.BookReader;
import com.adventurebook.library.LibraryBook;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** A catalog with one playable book, "good", and one that is not, "broken". */
public final class TestBooks {

    public static final BookCatalog CATALOG = () -> List.of(
            new BookReader().read("good", """
                    {
                      "title": "Good", "author": "Author", "difficulty": "EASY",
                      "sections": [
                        { "id": 7, "text": "Start", "type": "BEGIN", "options": [
                          { "description": "Jump", "gotoId": 8,
                            "consequence": { "type": "LOSE_HEALTH", "value": 3, "text": "Ouch" } },
                          { "description": "Walk", "gotoId": 8 },
                          { "description": "Fall", "gotoId": 8,
                            "consequence": { "type": "LOSE_HEALTH", "value": 10, "text": "Crash" } }
                        ] },
                        { "id": 8, "text": "Done", "type": "END" }
                      ]
                    }
                    """.getBytes(StandardCharsets.UTF_8)),
            new LibraryBook("broken", "Broken", null, BookDetails.NONE, List.of("The file is empty")));

    private TestBooks() {
    }
}
