# 4. Each choice has a command id and a move number

Accepted, December 2026

## Context

A choice can cost health, so it must count exactly once. Two things can go wrong:

- **The answer is lost.** After 3 seconds without a reply, nobody knows whether the choice was
  processed. The client has to send it again, and it must not cost health twice.
- **A second choice is sent by accident**, by a double click or from an old tab.

`exactly_once_v2` does not solve either of them. It covers what happens inside Kafka, and not the
way between the browser and the server.

## Decision

The client sends two things with each choice:

- **A command id**, a new UUID for each choice. A retry has the same one. The store keeps the last
  command of each game with its reply, so a retry gets the first reply again.
- **The move number** that the player saw. When the game has moved on, the choice is refused
  with 409.

A game takes the id of the command that starts it, so a retried start finds the same game. After a
503, the client offers only "Try again" and no other choice.

## Other options

- **The section instead of the move number.** A book can lead back to an earlier section, so an old
  choice could look current again. The Prisoner has such a loop.
- **Answer at once, and let the client ask for the result later.** No request would have to wait.
  But the client would be more complicated, for an answer that is there after about 0.1 seconds.

## Consequences

- A retry is always safe, also when the web server sends a request to another backend by itself.
- Only the last command of each game is remembered. An older one is refused because of its move
  number.
- The move number alone does not stop every double click. The answer can arrive between the two
  clicks, and the second would then choose in the next section. So the page also ignores the second
  click.
