# 7. Backends ask each other for games

Accepted, December 2026

## Context

With several backends, Kafka Streams gives each one a part of the games. Commands need no change for
that: any backend can write one to Kafka, the backend that has the game processes it, and the reply
reaches the one that waits. But reading a game went to the local store. With three backends, more
than half of the reads in a test answered "There is no such game".

Logins had a similar problem. They were in the memory of one backend, so the others did not know
them.

## Decision

**Games:** Kafka Streams knows which backend has a game. The one that gets the request asks that one
over HTTP, at `/internal/stores`. Accounts and the list of a player's games are read the same way.

**Logins:** they are in the topic `logins`, and every backend keeps a copy of all of them, as for
the added books. The cookie holds a random secret, and the topic only its hash.

## Other options

- **A full copy of the games on every backend.** No backend would have to ask another. But each
  would need the memory and the time for all games, and that is what adding backends should avoid.
- **Always send a player to the same backend.** This was tried for the logins. When backends were
  added, 9 of 12 players were logged out. It would not help with games, which are spread by game and
  not by player.
- **Read games through Kafka, like commands.** It needs no second way between backends, but each
  read would wait for a commit.

## Consequences

- Backends can be added and stopped while people play. No game or login was lost in the
  [tests](../simulation.md).
- When a backend stops, its games give errors for about 10 seconds, until others take them over. A
  standby copy of each store would shorten that, for more memory and traffic.
- At most three backends can process games, because the game topics have three partitions.
- `/internal/stores` checks no login and gives out password hashes. It exists only when several
  backends are set up, and the web server does not pass it on. In production, only the backends
  should be able to reach it.
