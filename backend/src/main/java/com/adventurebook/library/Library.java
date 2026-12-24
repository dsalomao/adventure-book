package com.adventurebook.library;

import com.adventurebook.library.AddResult.Added;
import com.adventurebook.library.AddResult.AlreadyThere;
import com.adventurebook.library.AddResult.Refused;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** All the books: those that come with the application and those that users added. */
@Component
@Primary
class Library implements BookCatalog {

    private final BookReader reader = new BookReader();
    private final BookCatalog files;
    private final AddedBooks added;

    Library(@Qualifier("fileBookCatalog") BookCatalog files, AddedBooks added) {
        this.files = files;
        this.added = added;
    }

    @Override
    public List<LibraryBook> findAll() {
        return Stream.concat(files.findAll().stream(), added.findAll().stream())
                .sorted(LISTING_ORDER)
                .toList();
    }

    @Override
    public Optional<LibraryBook> findById(String id) {
        return files.findById(id).or(() -> added.findById(id));
    }

    /**
     * Adds a book, but only one that can be played. The files that come with the application are
     * listed with their problems, while here the author is still there to fix them.
     */
    AddResult add(byte[] json) {
        LibraryBook book;
        try {
            book = reader.read(idOf(json), json);
        } catch (UnreadableBookException e) {
            return new Refused(List.of(e.getMessage()));
        }
        if (!book.playable()) {
            return new Refused(book.problems());
        }
        Optional<LibraryBook> same = findAll().stream().filter(book::hasSameContentAs).findFirst();
        if (same.isPresent()) {
            return new AlreadyThere(same.get());
        }
        added.add(book.id(), json);
        return new Added(book);
    }

    /**
     * The id comes from the content. So sending a file again after a lost answer cannot add it twice,
     * and a corrected book is another book, which leaves the games in the earlier one as they are.
     */
    private static String idOf(byte[] json) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(json);
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }
}
