package com.adventurebook.domain;

import java.util.List;

public record Section(int id, String text, SectionType type, List<Option> options) {

    public Section {
        // Ending sections have no "options" field in the book files.
        options = options == null ? List.of() : List.copyOf(options);
    }

    public boolean isEnding() {
        return type == SectionType.END;
    }
}
