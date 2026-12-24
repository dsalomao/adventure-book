# 2. Invalid books are listed, but cannot be played

Accepted, December 2026

## Context

The brief says when a book is invalid, and also asks for a page that lists all the books. Under its
rules none of the four supplied books is valid: one file is empty, and in the other three a section
that is not an ending has no options.

## Decision

The rules are applied as they are written. Every supplied book is listed. An invalid one shows all
of its problems and has no "Begin Quest" button, and the server also refuses to start it. The
supplied files are not changed.

"The Lamp at Gull Rock" was written for this project, so that there is a book to play.

A book that a user adds is treated differently: an invalid one is refused with its problems and is
not listed, because its author is still there to correct it.

## Other options

- **Hide invalid books.** The library would be empty, and nobody would know why.
- **Check only the sections that a player can reach.** The Prisoner could then be played, because
  nothing leads to its bad section. But the brief makes no such exception.
- **Correct the supplied files.** That would hide the problem from the people who supplied them.

## Consequences

- An unreadable file cannot stop the application or hide the other books.
- `BookValidator` finds every problem and not only the first, so an author can correct them all at
  once.
- The first thing a visitor sees is four books that they cannot play. The page puts the playable
  ones first, and says what is wrong with the others.
