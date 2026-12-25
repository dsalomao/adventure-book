# 3. Kafka is the only storage

Accepted, December 2026

## Context

Games have to be stored, and each choice is an event: it happened, and it does not change
afterwards. The full history of a game is worth keeping, and other programs should be able to follow
it.

The obvious choice is a relational database. For the objectives of the brief alone, it would also be
the simpler one.

## Decision

Kafka stores everything, and there is no database. Kafka Streams keeps the current state of each
game in a store, so that a game can be read by its id. A command, the new state, the event and the
reply are committed together (`exactly_once_v2`).

Two kinds of data are easy to confuse:

- **The state** is what the application uses. Kafka Streams backs up the store in a changelog topic,
  and loads it from there when the local copy is gone.
- **The history** is the topic `game-events`, kept forever. The application writes it, and the
  simulation reads it, but games are not rebuilt from it. So this is not event sourcing.

## Other options

- **PostgreSQL only.** One transaction for each choice, and any question about the data is one
  query. Other programs could not follow the games without more work.
- **PostgreSQL and Kafka.** The game would go on while Kafka is away. But there would be two systems
  to run, and an outbox to keep them in step, so that no event is lost or invented.

## Consequences

- State, event and reply cannot contradict each other, even after a crash.
- An answer waits for the next commit, which happens every 100 ms.
- Nobody can make a choice while Kafka is away. The client gets a 503 and can try again.
- Games are found by id only. Each other question needs a store of its own, as the list of a
  player's games does (`player-games`).
- After a start, no game can be read until the stores are loaded. That takes longer as the number of
  games grows, because no game is ever removed.
- The number of partitions of the game topics is fixed at three. With another number, Kafka would
  look for existing games in the wrong partition.

## When to change it

A database is worth adding when games must be searched by date or player, when someone needs
reports, or when loading the stores takes too long. A consumer can copy `game-events` into it. Games
are read and changed through the interfaces `GameQueries` and `GameCommands`, so the rules and the
client can stay as they are.
