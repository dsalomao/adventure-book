package com.adventurebook.domain;

import com.adventurebook.domain.Violation.Rule;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BookValidatorTest {

    @Test
    void acceptsABookWithOneBeginningAndSeveralEndings() {
        assertThat(rulesBrokenBy(begin(1, 2, 3), end(2), end(3))).isEmpty();
    }

    @Test
    void rejectsABookWithoutBeginning() {
        assertThat(rulesBrokenBy(node(1, 2), end(2))).containsExactly(Rule.NO_BEGINNING);
    }

    @Test
    void rejectsABookWithSeveralBeginnings() {
        assertThat(rulesBrokenBy(begin(1, 3), begin(2, 3), end(3))).containsExactly(Rule.SEVERAL_BEGINNINGS);
    }

    @Test
    void rejectsABookWithoutEnding() {
        assertThat(rulesBrokenBy(begin(1, 2), node(2, 1))).containsExactly(Rule.NO_ENDING);
    }

    @Test
    void rejectsAnOptionLeadingToAMissingSection() {
        assertThat(rulesBrokenBy(begin(1, 2, 99), end(2))).containsExactly(Rule.UNKNOWN_NEXT_SECTION);
    }

    @Test
    void rejectsANonEndingSectionWithoutOptions() {
        assertThat(rulesBrokenBy(begin(1, 2, 3), node(2), end(3))).containsExactly(Rule.NO_OPTIONS);
    }

    @Test
    void rejectsARepeatedSectionIdOnce() {
        assertThat(rulesBrokenBy(begin(1, 2), end(2), end(2), end(2))).containsExactly(Rule.DUPLICATE_SECTION_ID);
    }

    @Test
    void reportsEveryViolationOfAnEmptyBook() {
        assertThat(rulesBrokenBy()).containsExactly(Rule.NO_BEGINNING, Rule.NO_ENDING);
    }

    @Test
    void explainsWhatIsWrongWithTheSuppliedBooks() {
        assertThat(messagesFor("crystal-caverns"))
                .containsExactly("Section 666 is not an ending but has no options");
        assertThat(messagesFor("the-prisoner"))
                .containsExactly("Section 666 is not an ending but has no options");
        assertThat(messagesFor("pirates-jade-sea")).containsExactly(
                "Section 1 leads to section 999, which does not exist",
                "Section 666 is not an ending but has no options");
    }

    private static List<String> messagesFor(String book) {
        return BookValidator.validate(SuppliedBooks.load(book)).stream().map(Violation::message).toList();
    }

    private static List<Rule> rulesBrokenBy(Section... sections) {
        Book book = new Book("test", "Test", "Author", Difficulty.EASY, List.of(sections));
        return BookValidator.validate(book).stream().map(Violation::rule).toList();
    }

    private static Section begin(int id, int... nextIds) {
        return section(id, SectionType.BEGIN, nextIds);
    }

    private static Section node(int id, int... nextIds) {
        return section(id, SectionType.NODE, nextIds);
    }

    private static Section end(int id) {
        return section(id, SectionType.END);
    }

    private static Section section(int id, SectionType type, int... nextIds) {
        List<Option> options = Arrays.stream(nextIds)
                .mapToObj(nextId -> new Option("Go to " + nextId, nextId, null))
                .toList();
        return new Section(id, "Section " + id, type, options);
    }
}
