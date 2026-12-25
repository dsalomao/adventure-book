# 6. An added book never changes

Accepted, December 2026

## Context

The brief leaves open how books are added. A saved game refers to sections of its book, so a book
that changes under it could leave the player in a section that no longer exists. A processor also
needs the book for every choice, on every backend.

## Decision

A user adds a book as a JSON file in the format of the supplied books, checked by the same code.
**Its id is a hash of the file.** So the same id always means the same content, and a corrected book
is another book.

The file goes into the compacted topic `books`, as it was sent. Every backend keeps all of them in
memory, in what Kafka Streams calls a global table.

## Other options

- **A form to write a book in the browser.** More comfortable for authors, but a large feature of
  its own. The files already have a format.
- **A new version of the same book.** Better for authors, but each game would have to remember its
  version, and someone would have to own the book.
- **An ordinary consumer that fills a map.** Commands could arrive before it has read all the books,
  and choices in a book that is not there yet would be refused. A global table is loaded before the
  first command is processed.

## Consequences

- Sending a file again after a lost answer cannot add it twice.
- A game in an added book goes on after a restart.
- The corrected book is listed next to the earlier one, even with the same title. Nobody can remove
  a book.
- All books have to fit in the memory of each backend. With at most 512 KB for each, that is enough
  for a demo.
