package com.adventurebook.simulation;

import com.adventurebook.game.GameCommands;
import com.adventurebook.library.BookCatalog;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A few producers that send commands as many different users, at the rate that was asked for. The
 * commands take the same way through Kafka as those of the game screen, but not over HTTP.
 */
@Component
@OnlyInSimulation
class Producers {

    static final int MAX_PER_SECOND = 5_000;

    private static final Logger LOG = LoggerFactory.getLogger(Producers.class);

    private static final int PRODUCERS = 3;
    private static final int INTERVAL_MS = 20;

    /** When this many wait for a reply, Kafka is behind, and sending more would only pile up. */
    private static final int MAX_WAITING = 3_000;

    private final GameCommands commands;
    private final BookCatalog books;
    private final Measurements measurements;

    private final ScheduledExecutorService producers = Executors.newScheduledThreadPool(PRODUCERS);
    /** Each command waits for its reply, which costs almost nothing in a virtual thread. */
    private final ExecutorService requests = Executors.newVirtualThreadPerTaskExecutor();

    private final AtomicInteger users = new AtomicInteger();
    private final AtomicInteger waiting = new AtomicInteger();
    private volatile int perSecond;

    Producers(GameCommands commands, BookCatalog books, Measurements measurements) {
        this.commands = commands;
        this.books = books;
        this.measurements = measurements;
        for (int i = 0; i < PRODUCERS; i++) {
            producers.scheduleAtFixedRate(new Producer(), 0, INTERVAL_MS, TimeUnit.MILLISECONDS);
        }
    }

    /** @param perSecond how many commands all producers send together, and 0 to stop */
    void setRate(int perSecond) {
        this.perSecond = perSecond;
    }

    int rate() {
        return perSecond;
    }

    int users() {
        return users.get();
    }

    int waiting() {
        return waiting.get();
    }

    @PreDestroy
    void close() {
        producers.shutdownNow();
        requests.shutdownNow();
    }

    /** Its users act in turn, so a user never has two commands on the way. */
    private class Producer implements Runnable {

        private final Queue<SimulatedUser> idle = new ConcurrentLinkedQueue<>();
        private final List<SimulatedUser> own = new ArrayList<>();
        /** The part of a command that is left over when the rate does not divide evenly. */
        private double due;

        @Override
        public void run() {
            double share = (double) perSecond / PRODUCERS;
            due = perSecond == 0 ? 0 : due + share * INTERVAL_MS / 1000;
            for (; due >= 1; due--) {
                if (waiting.get() < MAX_WAITING) {
                    SimulatedUser user = nextUser(share);
                    waiting.incrementAndGet();
                    requests.execute(() -> act(user));
                }
            }
        }

        /** There is about one user for each command per second, so each acts about once a second. */
        private SimulatedUser nextUser(double share) {
            SimulatedUser user = own.size() < share ? null : idle.poll();
            if (user == null) {
                user = new SimulatedUser(users.incrementAndGet(), commands, books);
                own.add(user);
            }
            return user;
        }

        private void act(SimulatedUser user) {
            long start = System.nanoTime();
            try {
                user.act();
                measurements.answered(System.nanoTime() - start);
            } catch (RuntimeException e) {
                LOG.debug("A simulated user got no answer", e);
                measurements.notAnswered();
            } finally {
                waiting.decrementAndGet();
                idle.add(user);
            }
        }
    }
}
