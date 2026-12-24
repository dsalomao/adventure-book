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
- A player can create an account, and then finds their games in any browser. A guest can play too.
- "Add a book" on the home page adds a book from a JSON file, if the book can be played.
- An optional page, off by default, simulates many players at once and shows what Kafka does.
- Several backends can share the work, and can be added or stopped while people play.

## Run it

Needs Docker with Compose.

```
docker compose up --build --wait
```

Then open http://localhost:4200. The first build downloads its dependencies, so it takes longest.

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes
the data, which includes the accounts, the saved games and the added books.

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

## Look inside Kafka

[Kafbat UI](https://github.com/kafbat/kafka-ui) shows the topics, their messages and settings, and how
far behind each consumer is. It is optional and does not start with the rest:

```
docker compose up kafka-ui --wait
```

Then open http://localhost:8090. Play a game and look at the messages of `game-events` to see each
choice arrive. "Number of messages" is higher than what you find there, because it also counts the
markers that Kafka writes for each transaction.

It can also change things: create topics, edit their settings, add partitions and send messages. Use
a topic of your own for that, because these are the real saved games:

- **Do not add partitions to the topics of the game.** Kafka would look for some games in another
  partition than the one that has their state, and not find them.
- **Do not delete or purge them.** Kafka is the only storage.
- **The backend does not undo changed settings.** It sets them only when it creates a topic.

There is no login, so it is open only to this machine. To stop everything including Kafbat UI, use
`docker compose --profile kafka-ui down`. A plain `docker compose down` leaves it running.

## Test it

| Command                                    | What it runs                                         |
| ------------------------------------------ | ---------------------------------------------------- |
| `cd backend && ./mvnw test`                | Everything that needs no broker, and so no Docker.   |
| `cd backend && ./mvnw verify`              | The same, plus the application against a real Kafka. |
| `cd frontend && npm test -- --watch=false` | The client.                                          |

GitHub Actions runs all of these on every pull request, then starts the whole setup with Docker
Compose, checks its health, asks it for the books, starts a game, makes one choice, creates an account
with a game of its own and adds the example book. Last, it removes the containers, starts again and
checks that the games, the account and the added book are still there.

## How it fits together

The browser talks only to the backend, and Kafka is the only storage: there is no
database. The backend creates these topics when it starts.

| Topic               | Holds                                | Kept for |
| ------------------- | ------------------------------------ | -------- |
| `game-commands`     | What players asked for               | 7 days   |
| `game-events`       | What happened in each game           | Forever  |
| `game-replies`      | The answer to each command           | 1 hour   |
| `game-commands-dlq` | Commands that could not be processed | 30 days  |
| `account-commands`  | New accounts, with a password hash   | 1 hour   |
| `account-replies`   | Whether each account was created     | 1 hour   |
| `books`             | The JSON of each added book          | Forever  |
| `logins`            | Who is logged in, by a hashed secret | 1 day    |

The game topics are keyed by game id, so the messages of one game stay in order. Kafka Streams keeps
three stores, and backs up each one in a topic of its own (`adventure-book-...-changelog`):

| Store          | Holds                                          | Key                |
| -------------- | ---------------------------------------------- | ------------------ |
| `games`        | The current state of each game, and its player | Game id            |
| `player-games` | The game to continue in each book              | Player id          |
| `accounts`     | Name, player id and password hash              | Name in lower case |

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

| Answer | When                                                                  |
| ------ | --------------------------------------------------------------------- |
| 201    | The game started. Has its health, move number, and the first section  |
| 400    | The command id or book id is missing, or the command id is not a UUID |
| 404    | There is no such book                                                 |
| 403    | This game has started, and belongs to a player who is not logged in   |
| 409    | The book cannot be played, or this game has started and moved on      |
| 503    | No reply in 3 seconds. Try again with the same command id             |

The game gets the id of the command that starts it. That way a retry finds the same game.
Run the example again to see it, and use another UUID to start another game.

### Choose an option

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

| Answer | When                                                                      |
| ------ | ------------------------------------------------------------------------- |
| 200    | The game as it was after the last choice, in the same form as that answer |
| 400    | The game id is not a UUID                                                 |
| 403    | The game belongs to a player who is not logged in                         |
| 404    | There is no such game, or its book is gone                                |
| 409    | Its book can no longer be played                                          |
| 503    | The games are still being loaded from Kafka. Try again                    |

This does not go through Kafka. The backend reads its `games` store directly, which Kafka Streams
calls an interactive query. With several backends, each holds a part of the games. Kafka Streams knows
which one has a game, and the backend that gets the request asks that one over HTTP
(`/internal/stores`). The web server does not pass this address on to browsers, and with a single
backend it does not exist.

**What "Save Progress" does.** A choice is stored before it is answered, so there is never anything
unsaved. For a guest, the button reads the game back from the server, and says that it is saved only
when the server has the move on the screen. For a player who is logged in, it sends a `SaveGame`
command, which also makes this the game to continue in its book. "Back to Library" pauses the game:
nothing happens in it until the player returns.

**How the library finds the game.** It offers "Continue Quest" and "Start over" for the latest game in
each book. A new game replaces the earlier one at its first choice, or when the player saves it, so
"Start over" by mistake costs nothing. Who remembers the games depends on who plays:

|                          | Guest                         | Player with an account       |
| ------------------------ | ----------------------------- | ---------------------------- |
| The game itself          | Kafka                         | Kafka                        |
| Which game to continue   | This browser (`localStorage`) | Kafka (`player-games` store) |
| Who can open and play it | Anyone who has its address    | Only this player             |
| `playerId` in its events | `null`                        | The id of the player         |

### Players and their games

| Call                        | What it does                                                         |
| --------------------------- | -------------------------------------------------------------------- |
| `POST /api/players`         | Creates an account from a `name` and `password`, and logs in         |
| `POST /api/login`           | Logs in with a `name` and `password`                                 |
| `POST /api/logout`          | Logs out                                                             |
| `GET /api/player`           | Says who is logged in. 204 for a guest                               |
| `GET /api/games`            | The game to continue in each book, by book id. 401 for a guest       |
| `POST /api/games/{id}/save` | Makes this the game to continue, with a `commandId`. 401 for a guest |

**The player in Kafka.** The backend puts the id of the player who is logged in into each command. It
never takes it from the request. The processor refuses a command for another player's game, and
writes the id into the event. The events have the id and not the name, because they are kept
forever.

**From guest to player.** At the login, the client sends `SaveGame` for each game this browser
remembers, and they become the player's. When the account already has a game in the same book, that
one stays, and the guest's game stays in the browser. A guest's game also becomes the player's when
they make a choice in it while logged in.

**The list of games is a second view of the same events.** Commands are spread by game id, so the
games of one player are in different partitions. Kafka Streams sends each change through a topic
keyed by player id and builds the list from it. The list follows a moment after the reply.

**A name belongs to one player.** New accounts go through Kafka keyed by name, so two requests for the
same name are handled one after the other, and the second is refused.

**Logging in.** Passwords are hashed with BCrypt before they go to Kafka. A login is a random secret in
a cookie that scripts cannot read (`HttpOnly`) and that other sites cannot use (`SameSite=Strict`).
The `logins` topic holds a hash of the secret and the player it stands for, and every backend keeps a
copy of that topic. So a login works on every backend, survives a restart, and ends after a day or at
the logout. Not done, because this is a demo: HTTPS with a `Secure` cookie, a limit on login attempts,
and changing or resetting a password.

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
- **Anyone can add a book, and nobody can remove one.** A book does not record who
  added it, and a guest can add one too.

Search and filters run in the browser, because it already has the whole list. A library of thousands
of books would need them on the server.

## Simulation

A page that lets up to 5,000 simulated users play at once, to see how the application behaves under
load. It is off by default. To turn it on, stop the normal setup, which uses the same ports, and run:

```
docker compose -f compose.yaml -f compose.simulation.yaml up --build --wait
```

Then open http://localhost:4200/simulation, press "Simulate" and move the slider. The page shows some
of the events as they arrive, and four charts: events per second, the same for each backend, the time
until an answer, and how many commands wait for one.

- **It has data of its own.** Events are never deleted, so simulated games must not mix with real
  ones. This setup has its own containers and Kafka volume. The same command with `down -v` instead
  of `up --build --wait` deletes them, and leaves the normal setup alone.
- **It is a module of its own.** Everything is in the `simulation` packages of the backend and the
  client, behind the setting `simulation.enabled` (`SIMULATION_ENABLED=true`). Without it, the
  producers, the listener and the page are not there. `GET /api/simulation` still tells the client
  that the simulation is off, and `/simulation` then says how to turn it on.
- **Three producers send commands as different users.** The commands go through Kafka and the game
  rules like those of a real player with an account, but do not pass through HTTP. So the charts show
  the limits of Kafka and the processing, and not of the web server.
- **The page shows what really arrived.** A listener reads `game-events` from Kafka, and the backend
  passes a summary on to the page twice a second (server-sent events). At high volume the page
  animates a few single events and adds up the others, such as "+2,400 more events". The numbers
  and charts count all of them.
- **It stops by itself** when no page is open.

When Kafka falls behind, the "events in Kafka" line drops below "asked for" and the time until an
answer grows. At most 3,000 commands wait at the same time, and what comes on top is not sent.

### Add backends while it runs

This setup shows what more backends do. It starts with one:

```
docker compose -f compose.scaling.yaml up --build --wait
```

Open http://localhost:4200/simulation, press "Simulate" and move the slider to the end. "Events in
Kafka" stays below "asked for", because one backend cannot keep up. Then add two more:

```
docker compose -f compose.scaling.yaml --profile more up --wait
```

The page shows them as "getting ready" for about a minute, while they copy the games from Kafka. Then
each backend takes one of the three partitions. `docker compose -f compose.scaling.yaml stop backend-3`
takes one away again. The first command with `--profile more down -v` instead of `up --build --wait`
deletes everything.

Measured on a machine with 4 cores, asking for 5,000 events per second:

|                             | One backend  | Three backends |
| --------------------------- | ------------ | -------------- |
| Events per second           | About 2,200  | About 3,800    |
| Half of the answers came in | 1.1 to 1.8 s | 0.1 to 0.15 s  |

Three backends do not give three times as much here, because Kafka, the simulated users and the
browser need the same 4 cores. The numbers are different on every machine.

- **Each backend gets half a processor core**, so that one reaches its limit before the machine does.
  They also run with only Java's quick compiler. Otherwise a backend gets faster for minutes, which
  would look like an effect of adding backends.
- **Three is the most that can work**, because the game topics have three partitions. A fourth would
  wait as a spare.
- **Changing the number of backends is noticed.** When the new ones take over, answers stop for
  about 5 seconds. When one stops or crashes, its part of the games gives errors for about 10 seconds,
  until Kafka gives it to the others. No game and no login was lost in these tests, and the client can
  send a command again without it counting twice.
- **The simulated users run in a process of their own**, which processes no games.

## Assumptions

- Health cannot go above 10. The brief gives a starting value but no maximum.
- Reaching any ending alive is a win, because the books do not mark bad endings.
- The consequence of a choice comes before the move, so dying on the way to an ending is a loss.
- A book is also invalid when two sections share an id. This is not in the brief, but the next
  section would be ambiguous.
- "Adventures available" counts only the books that can be played.
