# 5. Every choice is saved, and an account is optional

Accepted, December 2026

## Context

The brief asks for a way to save the progress in a book, and the design has a "Save Progress"
button. It says nothing about users. But a saved game is only useful to someone who can find it
again.

## Decision

**Every choice is stored before it is answered**, so there is never anything unsaved. "Save
Progress" confirms that the server has the game as the page shows it. For a player with an account,
it also makes this game the one to continue in its book.

**Nobody needs an account.** For a guest, the browser remembers the id of the game to continue in
each book. With an account the server remembers it, so the games are there in any browser, and only
that player can open them. The games of a guest move to the account at the login. When the account
already has a game in the same book, that game stays the one to continue.

The server takes the player from the login and never from the request. Events have the player's id
and not the name, because they are kept forever.

## Other options

- **Save only when the button is pressed.** Closing the page would lose the choices since then, and
  players could undo a bad choice by loading.
- **An account for everyone.** Simpler to build, but a reader who wants to try one book would have
  to register first.
- **No accounts.** Enough for the brief, but a game would be lost with the browser's data.

## Consequences

- The button does less than players may expect, so the page says what it did.
- A choice cannot be undone.
- There is one game to continue in each book. A new game replaces it at its first choice.
- Anyone who has the address of a guest's game can play it. The id is random, so it cannot be
  guessed.
- The application now holds passwords, as BCrypt hashes. What a real product would need on top is
  listed in the [README](../../README.md#not-done).
