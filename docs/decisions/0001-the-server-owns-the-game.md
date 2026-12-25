# 1. The server owns the rules and the state of a game

Accepted, December 2026

## Context

A game needs rules: what a choice does to the player's health, when the player dies, and when a book
ends. They could run in the browser, which has to show the result anyway, or on the server.

## Decision

The rules run only on the server, in the `domain` package, in plain Java. The client sends which
option was chosen. It never sends health or the next section, and the answer does not say what the
next options would do.

`domain` uses nothing but the JDK, and `game` does not know Kafka. `DomainDependenciesTest` fails
when that changes.

## Other options

**The client plays the whole book by itself.** It would need no request for each choice and could
work offline. But players could read or change the rules in their browser, and saving would have to
trust what the client sends.

## Consequences

- The rules are tested without a server, a browser or Kafka.
- Saving came almost for free, because the server already has every game.
- Each choice needs an answer from the server, which takes about 0.1 to 0.15 seconds. For a game
  that is mostly reading, this is fine.
- Nobody can play while the server is away.
