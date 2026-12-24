# Adventure Book

An interactive adventure book, built with Java, Spring Boot, Kafka and Angular.

## Status

- The game rules are in place, in `backend/src/main/java/com/adventurebook/domain`.
- The home page lists the books, with search and filters. Books that break the rules are listed with
  the reasons and cannot be played.
- "Begin Quest" opens a book and plays it to an ending, with every command and reply going through
  Kafka.
- The game screen shows the player's health, what each choice did to it, and why a player died.
- Every choice is saved. A player can close the page and continue later from the library, and
  reloading the page keeps the game.
- "Add a book" on the home page adds a book from a JSON file, if the book can be played.

## Run it

Needs Docker with Compose.

```
docker compose up --build --wait
```

Then open http://localhost:4200. The first build downloads its dependencies, so it takes longest.

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes
the data, which includes the saved games and the added books.

## Work on it

Needs Java 21, Node 22.22.3 or later, and Docker for Kafka. Run each part in its own terminal:

```
docker compose up kafka --wait
```

```
cd backend
./mvnw spring-boot:run
```

```
cd frontend
npm ci
npm start
```

The client is at http://localhost:4200 and passes calls to `/api` on to the backend at
http://localhost:8080. Stop the Compose `backend` and `frontend` first, as they use the same ports.

## Test it

| Command                                    | What it runs                                          |
| ------------------------------------------ | ----------------------------------------------------- |
| `cd backend && ./mvnw test`                | Everything that needs no broker, and so no Docker.    |
| `cd backend && ./mvnw verify`              | The same, plus the application against a real Kafka.  |
| `cd frontend && npm test -- --watch=false` | The client.                                           |

GitHub Actions runs all of these on every pull request, then starts the whole setup with Docker
Compose, checks its health, asks it for the books, starts a game, makes one choice and adds the
example book. Last, it removes the containers, starts again and checks that the game and the added
book are still there.

## How it fits together

The browser talks only to the backend, and Kafka is the only storage: there is no
database. The backend creates these topics when it starts.

| Topic               | Holds                                | Kept for               |
| ------------------- | ------------------------------------ | ---------------------- |
| `game-commands`     | What players asked for               | 7 days                 |
| `game-events`       | What happened in each game           | Forever                |
| `game-replies`      | The answer to each command           | 1 hour                 |
| `game-commands-dlq` | Commands that could not be processed | 30 days                |
| `books`             | The JSON of each added book          | Forever                |

The game topics are keyed by game id, so the messages of one game stay in order. Kafka Streams also
creates `adventure-book-games-changelog`, its backup of the current state of each game.

The game rules use nothing but the JDK, and a test fails if they start to depend on Spring or Kafka.

The setup has one Kafka broker and one copy of the data. That suits a demo, not production.

### The path of a command

1. The client calls the backend with a command id that it made up.
2. The backend writes the command to `game-commands` and waits up to 3 seconds for the reply.
3. A Kafka Streams processor reads the game from its `games` store and asks the plain Java rules what
   happens.
4. It writes the new state, one event and the reply. They are committed together or not at all
   (`exactly_once_v2`). Commits happen every 100 ms, so an answer takes about that long.
5. The backend gets the committed reply, finds the waiting request by its correlation id, and answers.

When no reply comes, the answer is 503 and nobody knows yet whether the command was processed. The
client sends it again with the same command id: the store remembers the last command of each game and
its reply, so the retry gets that reply and nothing happens twice.

A command that cannot be read goes to `game-commands-dlq`, and the next ones are processed as usual.

`/api/health` is down until the games are loaded from Kafka, a few seconds after a start, or about
10 seconds after a crash.

### Start a game

```
curl -i http://localhost:8080/api/games -H 'Content-Type: application/json' \
  -d '{"commandId": "3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11", "bookId": "the-lamp-at-gull-rock"}'
```

| Answer | When                                                                        |
| ------ | --------------------------------------------------------------------------- |
| 201    | The game started. Has its health, move number, and the first section        |
| 400    | The command id or book id is missing, or the command id is not a UUID       |
| 404    | There is no such book                                                       |
| 409    | The book cannot be played, or this game has started and moved on            |
| 503    | No reply in 3 seconds. Try again with the same command id                   |

The game gets the id of the command that starts it. That way a retry finds the same game.
Run the example again to see it, and use another UUID to start another game.

### Choose an option

```
curl -i http://localhost:8080/api/games/3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11/choices \
  -H 'Content-Type: application/json' \
  -d '{"commandId": "8f8f3f3c-31b0-4f0e-9d0c-5b0c8d2f9a77", "moveNumber": 0, "optionIndex": 1}'
```

`optionIndex` counts from 0. `moveNumber` is the one in the last answer.

| Answer | When                                                                            |
| ------ | ------------------------------------------------------------------------------- |
| 200    | The choice was made. Has the health, what the choice did, and the next section  |
| 400    | A field is missing, an id is not a UUID, or the section has no such option      |
| 404    | There is no such game                                                           |
| 409    | The choice is for another move, the game is over, or its book is not playable   |
| 503    | No reply in 3 seconds. Try again with the same command id                       |

`consequence` in the answer has the text from the book and `healthChange`, the health really lost or
gained: a player with 4 health who takes 6 damage loses 4. It is `null` when the choice did nothing to
the player. The answer never says what the next options would do, so players cannot look it up in
their browser. The rules run only on the server, and the client shows the numbers it gets.

The command id and the move number protect against different things:

- **A retry** has the same command id and gets the first reply again, so it costs no health twice.
- **A double click or an old page** sends a new command for a move that is already made. Its move
  number is out of date, so it is refused.

After a 503 for a choice, the game screen offers only "Try again", which sends the same command. The first one may
still be processed, so another choice could be for a move that is already over.

### Continue a game

```
curl -i http://localhost:8080/api/games/3f0c8a52-6f0e-4a55-9a59-0f6d1f6c7a11
```

| Answer | When                                                                         |
| ------ | ---------------------------------------------------------------------------- |
| 200    | The game as it was after the last choice, in the same form as that answer    |
| 400    | The game id is not a UUID                                                    |
| 404    | There is no such game, or its book is gone                                   |
| 409    | Its book can no longer be played                                             |
| 503    | The games are still being loaded from Kafka. Try again                       |

This does not go through Kafka. The backend reads its `games` store directly, which Kafka Streams
calls an interactive query. It works because the one backend holds every game. With several, each
would hold a part, and a request would have to be passed on to the right one.

**What "Save Progress" does.** A choice is stored before it is answered, so there is never anything
unsaved. The button reads the game back from the server, and says that it is saved only when the
server has the move on the screen. "Back to Library" pauses the game: nothing happens in it until
the player returns.

**How the library finds the game.** There are no accounts, so the server cannot tell whose game is
whose. The browser remembers the id of the latest game in each book, and nothing else about it. The
library then offers "Continue Quest" and "Start over". A new game replaces the earlier one at its
first choice, or when the player saves it, so "Start over" by mistake costs nothing. In another
browser, the address of the game (`/games/...`) opens it. Anyone who has that address can play it.

## Books

The library has the books that come with the application and the books that users add. `/api/books`
lists them without their story. The first ones are the JSON files in
`backend/src/main/resources/books`, which the backend reads once, when it starts.

None of the four supplied books can be played under the rules of the brief, and they are kept as they
were supplied:

| Book                    | Why it is invalid                                                    |
| ----------------------- | -------------------------------------------------------------------- |
| Dragon Quest            | The file is empty                                                    |
| Pirates of the Jade Sea | Section 1 leads to section 999, which is missing; 666 has no options |
| The Crystal Caverns     | Section 666 is not an ending but has no options                      |
| The Prisoner            | Section 666 is not an ending but has no options                      |

"The Lamp at Gull Rock" was written for this project, so that there is a book to play.

The design shows a description, genre, duration and tags that the supplied files do not have. They are
the optional fields `description`, `genre`, `duration` and `tags`, and the page leaves out what is
missing. "Chapters" is the number of sections.

### Add a book

"Add a book" on the home page takes a JSON file in the format of the supplied books. The page also
offers an [example](frontend/public/example-book.json) to start from. Without the page:

```
curl -i http://localhost:8080/api/books -H 'Content-Type: application/json' \
  --data-binary @frontend/public/example-book.json
```

| Answer | When                                                                             |
| ------ | -------------------------------------------------------------------------------- |
| 201    | The book is in the library. Has what the library shows about it                  |
| 200    | A book with the same content was already there, and nothing changed              |
| 413    | The file is larger than 512 KB                                                   |
| 422    | The book cannot be played. `problems` has every reason                           |
| 503    | Not confirmed that the book is stored. Try again with the same file              |

- **Only playable books are added.** The supplied files are listed with their problems, but someone
  who adds a book is still there to correct it.
- **The id comes from the content of the file.** Sending a file again after a lost answer cannot add
  it twice. A corrected book is another book, even with the same title, so nobody's saved game
  changes under them.
- **Books are stored in the `books` topic as they were sent.** Every backend keeps a copy of the
  whole topic in memory, which Kafka Streams calls a global table. It is loaded before the first
  command is processed, so a game in an added book goes on after a restart. With several backends,
  the others list a new book a moment later.
- **Anyone can add a book, and nobody can remove one.** There are no accounts, so the backend could
  not tell who may.

Search and filters run in the browser, because it already has the whole list. A library of thousands
of books would need them on the server.

## Assumptions

- Health cannot go above 10. The brief gives a starting value but no maximum.
- Reaching any ending alive is a win, because the books do not mark bad endings.
- The consequence of a choice comes before the move, so dying on the way to an ending is a loss.
- A book is also invalid when two sections share an id. This is not in the brief, but the next
  section would be ambiguous.
- "Adventures available" counts only the books that can be played.
