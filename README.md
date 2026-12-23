# Adventure Book

An interactive adventure book, built with Java, Spring Boot, Kafka and Angular.

## Status

- The game rules are in place, in `backend/src/main/java/com/adventurebook/domain`.
- The backend, the client and Kafka start together and can reach each other. The page shows whether
  the game server is ready.
- The library and the game itself come next.

## Run it

Needs Docker with Compose.

```
docker compose up --build --wait
```

Then open http://localhost:4200. The first build downloads its dependencies, so it takes longest.

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes
the data, which will include saved games.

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

| Command                                    | What it runs                                         |
| ------------------------------------------ | ---------------------------------------------------- |
| `cd backend && ./mvnw test`                | The game rules. Does not need Docker.                |
| `cd backend && ./mvnw verify`              | The same, plus the application against a real Kafka. |
| `cd frontend && npm test -- --watch=false` | The client.                                          |

GitHub Actions runs all of these on every pull request, then starts the whole setup with Docker
Compose and checks its health.

## How it fits together

The browser talks only to the backend, and Kafka is the only storage: there is no
database. The backend creates these topics when it starts. They stay empty until the library and the
game are built.

| Topic               | Holds                                | Kept for               |
| ------------------- | ------------------------------------ | ---------------------- |
| `game-commands`     | What players asked for               | 7 days                 |
| `game-events`       | What happened in each game           | Forever                |
| `game-replies`      | The answer to each command           | 1 hour                 |
| `game-commands-dlq` | Commands that could not be processed | 30 days                |
| `books`             | Each book                            | Latest version of each |

The game topics are keyed by game id, so the messages of one game stay in order.

The game rules use nothing but the JDK, and a test fails if they start to depend on Spring or Kafka.

The setup has one Kafka broker and one copy of the data. That suits a demo, not production.

## Assumptions

- Health cannot go above 10. The brief gives a starting value but no maximum.
- Reaching any ending alive is a win, because the books do not mark bad endings.
- The consequence of a choice comes before the move, so dying on the way to an ending is a loss.
- A book is also invalid when two sections share an id. This is not in the brief, but the next
  section would be ambiguous.
