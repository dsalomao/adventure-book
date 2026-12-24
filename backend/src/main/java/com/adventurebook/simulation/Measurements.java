package com.adventurebook.simulation;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Collects what happens between two looks at it. */
@Component
@OnlyInSimulation
class Measurements {

    /** The page animates single events only up to this many, and counts the others. */
    static final int MAX_SHOWN = 6;

    /** One event from Kafka, as the page shows it. */
    record Happening(String user, String what) {
    }

    /**
     * What happened since the last one.
     *
     * @param shown         some of the events, at most {@link #MAX_SHOWN}
     * @param medianMillis  null when nothing was answered
     * @param slowestMillis the time that 95% of the answers stayed under, or null
     */
    record Interval(
            int events, int gamesFinished, List<Happening> shown,
            Integer medianMillis, Integer slowestMillis, int notAnswered) {
    }

    private int events;
    private int gamesFinished;
    private int notAnswered;
    private List<Happening> shown = new ArrayList<>();
    private List<Long> answerNanos = new ArrayList<>();

    synchronized void happened(Happening happening, boolean gameFinished) {
        events++;
        if (gameFinished) {
            gamesFinished++;
        }
        if (shown.size() < MAX_SHOWN) {
            shown.add(happening);
        }
    }

    synchronized void answered(long nanos) {
        answerNanos.add(nanos);
    }

    synchronized void notAnswered() {
        notAnswered++;
    }

    synchronized Interval next() {
        List<Long> sorted = answerNanos.stream().sorted().toList();
        var interval = new Interval(events, gamesFinished, shown,
                percentile(sorted, 0.5), percentile(sorted, 0.95), notAnswered);
        events = 0;
        gamesFinished = 0;
        notAnswered = 0;
        shown = new ArrayList<>();
        answerNanos = new ArrayList<>();
        return interval;
    }

    private static Integer percentile(List<Long> sorted, double share) {
        return sorted.isEmpty() ? null : (int) (sorted.get((int) (sorted.size() * share)) / 1_000_000);
    }
}
