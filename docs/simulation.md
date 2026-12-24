# Simulation

A page that lets up to 5,000 simulated users play at once, to see how the application behaves under
load. It is off by default. To turn it on, stop the normal setup, which uses the same ports, and
run:

```
docker compose -f compose.yaml -f compose.simulation.yaml up --build --wait
```

Then open http://localhost:4200/simulation, press "Simulate" and move the slider. The page shows
some of the events as they arrive, and four charts: events per second, the same for each backend,
the time until an answer, and how many commands wait for one.

- **It has data of its own.** Events are never deleted, so simulated games must not mix with real
  ones. This setup has its own containers and Kafka volume. The same command with `down -v` instead
  of `up --build --wait` deletes them, and leaves the normal setup alone.
- **It is a module of its own.** Everything is in the `simulation` packages of the backend and the
  client, behind the setting `simulation.enabled` (`SIMULATION_ENABLED=true`). Without it, the
  producers, the listener and the page are not there. `GET /api/simulation` still tells the client
  that the simulation is off, and `/simulation` then says how to turn it on.
- **Three producers send commands as different users.** The commands go through Kafka and the game
  rules like those of a real player with an account, but do not pass through HTTP. So the charts
  show the limits of Kafka and the processing, and not of the web server.
- **The page shows what really arrived.** A listener reads `game-events` from Kafka, and the backend
  passes a summary on to the page twice a second (server-sent events). At high volume the page
  animates a few single events and adds up the others, such as "+2,400 more events". The numbers and
  charts count all of them.
- **It stops by itself** when no page is open.

When Kafka falls behind, the "events in Kafka" line drops below "asked for" and the time until an
answer grows. At most 3,000 commands wait at the same time, and what comes on top is not sent.

## Add backends while it runs

This setup shows what more backends do. It starts with one:

```
docker compose -f compose.scaling.yaml up --build --wait
```

Open http://localhost:4200/simulation, press "Simulate" and move the slider to the end. "Events in
Kafka" stays below "asked for", because one backend cannot keep up. Then add two more:

```
docker compose -f compose.scaling.yaml --profile more up --wait
```

The page shows them as "getting ready" for about a minute, while they copy the games from Kafka.
Then each backend takes one of the three partitions.
`docker compose -f compose.scaling.yaml stop backend-3` takes one away again. The first command with
`--profile more down -v` instead of `up --build --wait` deletes everything.

Measured on a machine with 4 cores, asking for 5,000 events per second:

|                             | One backend  | Three backends |
| --------------------------- | ------------ | -------------- |
| Events per second           | About 2,200  | About 3,800    |
| Half of the answers came in | 1.1 to 1.8 s | 0.1 to 0.15 s  |

Three backends do not give three times as much here, because Kafka, the simulated users and the
browser need the same 4 cores. The numbers are different on every machine.

- **Each backend gets half a processor core**, so that one reaches its limit before the machine
  does. They also run with only Java's quick compiler. Otherwise a backend gets faster for minutes,
  which would look like an effect of adding backends.
- **Three is the most that can work**, because the game topics have three partitions. A fourth would
  wait as a spare.
- **Changing the number of backends is noticed.** When the new ones take over, answers stop for
  about 5 seconds. When one stops or crashes, its part of the games gives errors for about 10
  seconds, until Kafka gives it to the others. No game and no login was lost in these tests, and the
  client can send a command again without it counting twice.
- **The simulated users run in a process of their own**, which processes no games.
