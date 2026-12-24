package com.adventurebook.library;

import com.adventurebook.domain.Book;
import com.adventurebook.domain.Consequence;
import com.adventurebook.domain.ConsequenceType;
import com.adventurebook.domain.Difficulty;
import com.adventurebook.domain.Option;
import com.adventurebook.domain.Section;
import com.adventurebook.domain.SectionType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookReaderTest {

    private static final String COMPLETE = """
            {
              "title": "Test", "author": "Author", "difficulty": "EASY", "unknown": "",
              "description": "About", "genre": "Mystery", "duration": "5 min", "tags": ["Storm"],
              "sections": [
                { "id": 1, "text": "Start", "type": "BEGIN", "options": [
                  { "description": "Go", "gotoId": "500",
                    "consequence": { "type": "LOSE_HEALTH", "value": "3", "text": "Ouch" } }
                ] },
                { "id": "500", "text": "Done", "type": "END" }
              ]
            }
            """;

    @Test
    void readsTheStoryWithNumbersWrittenAsStrings() {
        assertThat(read(COMPLETE).book()).isEqualTo(new Book("test", "Test", "Author", Difficulty.EASY, List.of(
                new Section(1, "Start", SectionType.BEGIN, List.of(
                        new Option("Go", 500, new Consequence(ConsequenceType.LOSE_HEALTH, 3, "Ouch")))),
                new Section(500, "Done", SectionType.END, List.of()))));
    }

    @Test
    void readsTheOptionalDetails() {
        assertThat(read(COMPLETE).details())
                .isEqualTo(new BookDetails("About", "Mystery", "5 min", List.of("Storm")));
        assertThat(read("""
                { "title": "Test", "difficulty": "EASY", "sections": [] }""").details())
                .isEqualTo(BookDetails.NONE);
    }

    @Test
    void readsAnInvalidBookAndReportsItsProblems() {
        LibraryBook book = read(COMPLETE.replace("\"gotoId\": \"500\"", "\"gotoId\": 999"));

        assertThat(book.playable()).isFalse();
        assertThat(book.problems()).containsExactly("Section 1 leads to section 999, which does not exist");
    }

    @ParameterizedTest(name = "{0} replaced by {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "title": "Test",    |                    | title
            "EASY"              | "IMPOSSIBLE"       | difficulty
            "id": 1,            |                    | sections[0].id
            "id": 1,            | "id": "",          | sections[0].id
            "id": 1,            | "id": 1.5,         | sections[0].id
            "id": "500"         | "id": "abc"        | sections[1].id
            , "type": "END"     |                    | section 500, type
            "text": "Start",    |                    | section 1, text
            "text": "Start",    | "text": " ",       | section 1, text
            "description": "Go",|                    | section 1, option description
            "gotoId": "500",    |                    | sections[0].options[0].gotoId
            "LOSE_HEALTH"       | null               | section 1, consequence type
            "value": "3"        | "value": "-3"      | sections[0].options[0].consequence
            """)
    void saysWhereAValueIsMissingOrWrong(String original, String replacement, String place) {
        assertThat(COMPLETE).contains(original);
        String json = COMPLETE.replace(original, replacement == null ? "" : replacement);

        assertThatThrownBy(() -> read(json))
                .isInstanceOf(UnreadableBookException.class)
                .hasMessage("The file has a missing or wrong value at " + place);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            ``                     | The file is empty
            null                   | The file does not contain a book
            { "title": oops }      | The file is not valid JSON
            []                     | The file has a missing or wrong value at the top level
            { "tags": [null] }     | The file has a missing or wrong value at the top level
            { "sections": [null] } | The file has a missing or wrong value at the top level
            """)
    void refusesAFileThatIsNotABook(String json, String message) {
        assertThatThrownBy(() -> read(json))
                .isInstanceOf(UnreadableBookException.class)
                .hasMessage(message);
    }

    private static LibraryBook read(String json) {
        return new BookReader().read("test", json.getBytes(StandardCharsets.UTF_8));
    }
}
