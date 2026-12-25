# Adventure Book

An interactive adventure book: pick a book, read a section, choose what to do next, and try to reach
an ending before your health runs out. Built with Angular, Java, Spring Boot and Kafka.

![The home page with the list of books, a search box and filters](docs/images/library.png)

![The game screen after a choice that cost 4 health](docs/images/game.png)

## Run it

Needs Docker with Compose, and the ports 4200, 8080 and 9092 free.

```
docker compose up --build --wait
```

Then open http://localhost:4200. The first build downloads its dependencies, so it takes longest.

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes the
data, which includes the accounts, the saved games and the added books.

**Start with "The Lamp at Gull Rock".** It is the only book you can play at first, and was written
for this project, because [none of the four supplied books is valid](#the-supplied-books). Taking
the first option each time kills you in three choices. To add a second book, use "Add a book", which
offers an example file.

## What it does

| Objective            | What there is                                                                                                                                      |
| -------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------- |
| 1. Home page         | Lists all books, with search and filters by genre and difficulty. Invalid books show what is wrong with them and cannot be played                  |
| 2. Play              | Shows a section and its choices until an ending. The header has the book, the health, "Save Progress" and "Back to Library", which pauses the game |
| 3. Consequences      | A choice can cost or give health. The page says what happened, and at zero health the player dies and the game is over                             |
| 4. Save (extra)      | Every choice is saved as it is made. A game continues after closing the page, and on any browser with an optional account                          |
| 5. Add books (extra) | "Add a book" takes a JSON file in the format of the supplied books. A book that cannot be played is refused with every reason                      |

Beyond the brief: optional accounts, several backends that share the games, and a
[simulation](docs/simulation.md) of many players at once.

### The supplied books

They break the rules of the brief, so they are listed with the reasons and cannot be played. The
files are as they were supplied.

| Book                    | Why it is invalid                                                    |
| ----------------------- | -------------------------------------------------------------------- |
| Dragon Quest            | The file is empty                                                    |
| Pirates of the Jade Sea | Section 1 leads to section 999, which is missing; 666 has no options |
| The Crystal Caverns     | Section 666 is not an ending but has no options                      |
| The Prisoner            | Section 666 is not an ending but has no options                      |

### Where it differs from the design

- The files have no description, genre, duration or tags. These are optional fields, used by the two
  books of this project, and the page leaves out what is missing.
- The files have no section titles, hints below a choice or requirements such as "Requires:
  Strength", so the game screen does not show them.
- The game screen shows the health, which the text of the brief asks for and the design leaves out.

## How it works

```mermaid
flowchart LR
    browser[Angular client] -->|HTTP| rest[REST controllers]
    rest -->|1: command| commands[(game-commands)]
    commands --> processor[Kafka Streams processor]
    processor <-->|2: apply| rules[Game rules in plain Java]
    processor <--> store[(games store)]
    processor -->|3: event| events[(game-events)]
    processor -->|3: reply| replies[(game-replies)]
    replies -->|4: answer| rest
```

One Spring Boot application, one Angular client, and Kafka as the only storage. There is no
database.

1. The client sends a choice, the move number it last saw and a command id that it made up. It never
   sends health. The backend writes this as a command to Kafka and waits up to 3 seconds for the
   reply.
2. A Kafka Streams processor reads the game from its `games` store and asks the rules what happens.
3. It writes the new state, one event and the reply. They are committed together or not at all
   (`exactly_once_v2`). Commits happen every 100 ms, so an answer takes about that long.
4. The backend gets the committed reply, finds the waiting request by its correlation id, and
   answers.

When no reply comes, the answer is 503 and nobody knows yet whether the command was processed. The
client sends it again with the same command id. The store remembers the last command of each game
and its reply, so the retry gets that reply and nothing happens twice. A command that cannot be read
goes to `game-commands-dlq`, and the next ones are processed as usual.

The reasons for the main choices, and what was given up for them, are in the
[decision records](docs/decisions/README.md). The [HTTP API](docs/api.md) has a page of its own.

### What is in Kafka

The backend creates these topics when it starts.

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
three stores:

| Store          | Holds                                          | Key                |
| -------------- | ---------------------------------------------- | ------------------ |
| `games`        | The current state of each game, and its player | Game id            |
| `player-games` | The game to continue in each book              | Player id          |
| `accounts`     | Name, player id and password hash              | Name in lower case |

It backs up each store in a topic of its own (`adventure-book-...-changelog`), and that is where the
games come from after a restart. `game-events` is their history, and is not read for that.

### Where to find things

The client is in `frontend/src/app`, with a folder for each page. The books that come with the
application are in `backend/src/main/resources/books`. The backend is in
`backend/src/main/java/com/adventurebook`:

| Package      | What is there                                                                     |
| ------------ | --------------------------------------------------------------------------------- |
| `domain`     | The game rules and the checks of a book. A test keeps it free of Spring and Kafka |
| `game`       | Commands, events and the calls for games. A test keeps it free of Kafka           |
| `library`    | Reading, listing and adding books                                                 |
| `player`     | Accounts and logins                                                               |
| `kafka`      | Topics, processors and stores                                                     |
| `simulation` | The simulation, off by default                                                    |

## Work on it

Needs Java 21, Node 22.22.3 or later, and Docker for Kafka. Stop the setup above first with
`docker compose down`, as it uses the same ports. Then run each part in its own terminal, from the
root of the project:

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
http://localhost:8080.

### Test it

| Command                                    | What it runs                                         |
| ------------------------------------------ | ---------------------------------------------------- |
| `cd backend && ./mvnw test`                | Everything that needs no broker, and so no Docker.   |
| `cd backend && ./mvnw verify`              | The same, plus the application against a real Kafka. |
| `cd frontend && npm test -- --watch=false` | The client.                                          |

GitHub Actions runs all of these on every pull request. It also starts the whole setup with Docker
Compose, plays a move, creates an account and adds a book. Then it replaces the containers and
checks that all of it is still there.

### Look inside Kafka

[Kafbat UI](https://github.com/kafbat/kafka-ui) shows the topics, their messages and settings, and
how far behind each consumer is. It is optional and does not start with the rest:

```
docker compose up kafka-ui --wait
```

Then open http://localhost:8090. Play a game and look at the messages of `game-events` to see each
choice arrive. "Number of messages" is higher than what you find there, because it also counts the
markers that Kafka writes for each transaction.

It can also change things, and these are the real saved games:

- **Do not add partitions to the topics of the game.** Kafka would look for some games in another
  partition than the one that has their state, and not find them.
- **Do not delete or purge them.** Kafka is the only storage.
- **The backend does not undo changed settings.** It sets them only when it creates a topic.

There is no login, so it is open only to this machine. To stop everything including Kafbat UI, use
`docker compose --profile kafka-ui down`. A plain `docker compose down` leaves it running.

## Assumptions

Where the brief leaves a choice open:

- Health cannot go above 10. The brief gives a starting value but no maximum.
- Reaching any ending alive is a win, because the books do not mark bad endings.
- The consequence of a choice comes before the move, so dying on the way to an ending is a loss.
- A book is also invalid when two sections share an id, because the next section would be ambiguous.
- "Adventures Available" counts only the books that can be played, and "chapters" are sections.

## Not done

This is a demo. Before production it would need at least:

- **Three Kafka brokers.** There is one, with one copy of the data. Losing its volume loses
  everything.
- **Safer accounts:** HTTPS with a `Secure` cookie, a limit on login attempts, and a way to change
  or reset a password.
- **Control over added books.** Anyone can add one, and nobody can remove one.
- **Search on the server** for a library of thousands of books. It runs in the browser now, which
  already has the whole list.
