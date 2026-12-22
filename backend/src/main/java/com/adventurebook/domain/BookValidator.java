package com.adventurebook.domain;

import com.adventurebook.domain.Violation.Rule;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Checks a book and returns every violation, so that an author can fix them all at once. */
public final class BookValidator {

    private BookValidator() {
    }

    public static List<Violation> validate(Book book) {
        List<Violation> violations = new ArrayList<>();
        checkBeginning(book, violations);
        checkEnding(book, violations);
        Set<Integer> sectionIds = checkSectionIds(book, violations);
        for (Section section : book.sections()) {
            checkOptions(section, sectionIds, violations);
        }
        return List.copyOf(violations);
    }

    private static void checkBeginning(Book book, List<Violation> violations) {
        long beginnings = book.sections().stream()
                .filter(section -> section.type() == SectionType.BEGIN)
                .count();
        if (beginnings == 0) {
            violations.add(new Violation(Rule.NO_BEGINNING, "The book has no beginning"));
        } else if (beginnings > 1) {
            violations.add(new Violation(Rule.SEVERAL_BEGINNINGS,
                    "The book has " + beginnings + " beginnings instead of one"));
        }
    }

    private static void checkEnding(Book book, List<Violation> violations) {
        if (book.sections().stream().noneMatch(Section::isEnding)) {
            violations.add(new Violation(Rule.NO_ENDING, "The book has no ending"));
        }
    }

    /** Not in the brief, but with a repeated id the next section would be ambiguous. */
    private static Set<Integer> checkSectionIds(Book book, List<Violation> violations) {
        Set<Integer> seen = new HashSet<>();
        Set<Integer> reported = new HashSet<>();
        for (Section section : book.sections()) {
            if (!seen.add(section.id()) && reported.add(section.id())) {
                violations.add(new Violation(Rule.DUPLICATE_SECTION_ID,
                        "Several sections have the id " + section.id()));
            }
        }
        return seen;
    }

    private static void checkOptions(Section section, Set<Integer> sectionIds, List<Violation> violations) {
        if (!section.isEnding() && section.options().isEmpty()) {
            violations.add(new Violation(Rule.NO_OPTIONS,
                    "Section " + section.id() + " is not an ending but has no options"));
        }
        for (Option option : section.options()) {
            if (!sectionIds.contains(option.gotoId())) {
                violations.add(new Violation(Rule.UNKNOWN_NEXT_SECTION,
                        "Section " + section.id() + " leads to section " + option.gotoId()
                                + ", which does not exist"));
            }
        }
    }
}
