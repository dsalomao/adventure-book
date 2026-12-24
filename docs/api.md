# HTTP API

Everything is under `/api`. The examples call the backend at http://localhost:8080, and
http://localhost:4200 works too. A refusal has the standard problem format of
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457), with a `reason` where the client needs one. Only
a request that cannot be read, such as an id that is not a UUID, gets Spring's own short 400 answer.

| Call                           | What it does                                         |
| ------------------------------ | ---------------------------------------------------- |
| `GET /api/books`               | Lists the books, without their story                 |
| `POST /api/books`              | [Adds a book](#add-a-book)                           |
| `POST /api/games`              | [Starts a game](#start-a-game)                       |
| `POST /api/games/{id}/choices` | [Makes a choice](#choose-an-option)                  |
| `GET /api/games/{id}`          | [Reads a saved game](#continue-a-game)               |
| `/api/players`, `/api/login`…  | [Accounts and their games](#players-and-their-games) |
| `GET /api/health`              | Says whether commands get an answer                  |

`/api/health` is down until the games are loaded from Kafka, a few seconds after a start, or about
10 seconds after a crash.

## Start a game

```
curl -i http://localhost:8080/api/games -H 'Content-Type: application/json' \
  -d '{"commandId": "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11", "bookId": "the-lamp-at-gull-rock"}'
```

| Answer | When                                                                  |
| ------ | --------------------------------------------------------------------- |
| 201    | The game started. Has its health, move number, and the first section  |
| 400    | The command id or book id is missing, or the command id is not a UUID |
| 404    | There is no such book                                                 |
| 403    | This game has started, and belongs to a player who is not logged in   |
| 409    | The book cannot be played, or this game has started and moved on      |
| 503    | No reply in 3 seconds. Try again with the same command id             |

The game gets the id of the command that starts it. That way a retry finds the same game. Run the
example again to see it, and use another UUID to start another game.

## Choose an option

```
curl -i http://localhost:8080/api/games/3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11/choices \
  -H 'Content-Type: application/json' \
  -d '{"commandId": "8f8f3f3c-31b0-4f0e-9d0c-5b0c8d2f9a77", "moveNumber": 0, "optionIndex": 1}'
```

`optionIndex` counts from 0. `moveNumber` is the one in the last answer.

| Answer | When                                                                           |
| ------ | ------------------------------------------------------------------------------ |
| 200    | The choice was made. Has the health, what the choice did, and the next section |
| 400    | A field is missing, an id is not a UUID, or the section has no such option     |
| 403    | The game belongs to a player who is not logged in                              |
| 404    | There is no such game                                                          |
| 409    | The choice is for another move, the game is over, or its book is not playable  |
| 503    | No reply in 3 seconds. Try again with the same command id                      |

`consequence` in the answer has the text from the book and `healthChange`, the health really lost or
gained: a player with 4 health who takes 6 damage loses 4. It is `null` when the choice did nothing
to the player. The answer never says what the next options would do, so players cannot look it up in
their browser. The rules run only on the server, and the client shows the numbers it gets.

The command id and the move number protect against different things:

- **A retry** has the same command id and gets the first reply again, so it costs no health twice.
- **A double click or an old page** sends a new command for a move that is already made. Its move
  number is out of date, so it is refused.

After a 503 for a choice, the game screen offers only "Try again", which sends the same command. The
first one may still be processed, so another choice could be for a move that is already over.

## Continue a game

```
curl -i http://localhost:8080/api/games/3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11
```

| Answer | When                                                                      |
| ------ | ------------------------------------------------------------------------- |
| 200    | The game as it was after the last choice, in the same form as that answer |
| 400    | The game id is not a UUID                                                 |
| 403    | The game belongs to a player who is not logged in                         |
| 404    | There is no such game, or its book is gone                                |
| 409    | Its book can no longer be played                                          |
| 503    | The games are still being loaded from Kafka. Try again                    |

This does not go through Kafka. The backend reads its `games` store directly, which Kafka Streams
calls an interactive query. With several backends, each holds a part of the games. Kafka Streams
knows which one has a game, and the backend that gets the request asks that one over HTTP
(`/internal/stores`). The web server does not pass this address on to browsers, and with a single
backend it does not exist.

**What "Save Progress" does.** A choice is stored before it is answered, so there is never anything
unsaved. For a guest, the button reads the game back from the server, and says that it is saved only
when the server has the move on the screen. For a player who is logged in, it sends a `SaveGame`
command, which also makes this the game to continue in its book. "Back to Library" pauses the game:
nothing happens in it until the player returns.

**How the library finds the game.** It offers "Continue Quest" and "Start over" for the latest game
in each book. A new game replaces the earlier one at its first choice, or when the player saves it,
so "Start over" by mistake costs nothing. Who remembers the games depends on who plays:

|                          | Guest                         | Player with an account       |
| ------------------------ | ----------------------------- | ---------------------------- |
| The game itself          | Kafka                         | Kafka                        |
| Which game to continue   | This browser (`localStorage`) | Kafka (`player-games` store) |
| Who can open and play it | Anyone who has its address    | Only this player             |
| `playerId` in its events | `null`                        | The id of the player         |

## Players and their games

| Call                        | What it does                                                         |
| --------------------------- | -------------------------------------------------------------------- |
| `POST /api/players`         | Creates an account from a `name` and `password`, and logs in         |
| `POST /api/login`           | Logs in with a `name` and `password`                                 |
| `POST /api/logout`          | Logs out                                                             |
| `GET /api/player`           | Says who is logged in. 204 for a guest                               |
| `GET /api/games`            | The game to continue in each book, by book id. 401 for a guest       |
| `POST /api/games/{id}/save` | Makes this the game to continue, with a `commandId`. 401 for a guest |

**The player in Kafka.** The backend puts the id of the player who is logged in into each command.
It never takes it from the request. The processor refuses a command for another player's game, and
writes the id into the event. The events have the id and not the name, because they are kept
forever.

**From guest to player.** At the login, the client sends `SaveGame` for each game this browser
remembers, and they become the player's. When the account already has a game in the same book, that
one stays, and the guest's game stays in the browser. A guest's game also becomes the player's when
they make a choice in it while logged in.

**The list of games is a second view of the same events.** Commands are spread by game id, so the
games of one player are in different partitions. Kafka Streams sends each change through a topic
keyed by player id and builds the list from it. The list follows a moment after the reply.

**A name belongs to one player.** New accounts go through Kafka keyed by name, so two requests for
the same name are handled one after the other, and the second is refused.

**Logging in.** Passwords are hashed with BCrypt before they go to Kafka. A login is a random secret
in a cookie that scripts cannot read (`HttpOnly`) and that other sites cannot use
(`SameSite=Strict`). The `logins` topic holds a hash of the secret and the player it stands for, and
every backend keeps a copy of that topic. So a login works on every backend, survives a restart, and
ends after a day or at the logout. Not done, because this is a demo: HTTPS with a `Secure` cookie, a
limit on login attempts, and changing or resetting a password.

## Add a book

"Add a book" on the home page takes a JSON file in the format of the supplied books. The page also
offers an [example](../frontend/public/example-book.json) to start from. Without the page:

```
curl -i http://localhost:8080/api/books -H 'Content-Type: application/json' \
  --data-binary @frontend/public/example-book.json
```

| Answer | When                                                                |
| ------ | ------------------------------------------------------------------- |
| 201    | The book is in the library. Has what the library shows about it     |
| 200    | A book with the same content was already there, and nothing changed |
| 413    | The file is larger than 512 KB                                      |
| 422    | The book cannot be played. `problems` has every reason              |
| 503    | Not confirmed that the book is stored. Try again with the same file |

- **Only playable books are added.** The supplied files are listed with their problems, but someone
  who adds a book is still there to correct it.
- **The id comes from the content of the file.** Sending a file again after a lost answer cannot add
  it twice. A corrected book is another book, even with the same title, so nobody's saved game
  changes under them.
- **Books are stored in the `books` topic as they were sent.** Every backend keeps a copy of the
  whole topic in memory, which Kafka Streams calls a global table. It is loaded before the first
  command is processed, so a game in an added book goes on after a restart. With several backends,
  the others list a new book a moment later.
- **Anyone can add a book, and nobody can remove one.** A book does not record who added it, and a
  guest can add one too.

Search and filters run in the browser, because it already has the whole list. A library of thousands
of books would need them on the server.
