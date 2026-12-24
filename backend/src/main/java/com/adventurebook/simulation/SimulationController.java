package com.adventurebook.simulation;

import com.adventurebook.simulation.Measurements.Interval;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Sets the volume of the simulation, and keeps the open pages up to date. All pages share one simulation. */
@RestController
@RequestMapping("/api/simulation")
@OnlyInSimulation
class SimulationController {

    private static final long INTERVAL_MS = 500;

    private final Producers producers;
    private final Measurements measurements;
    private final List<SseEmitter> pages = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private long lastUpdate = System.nanoTime();
    private Interval lastInterval;
    private long lastDuration;

    SimulationController(Producers producers, Measurements measurements) {
        this.producers = producers;
        this.measurements = measurements;
        clock.scheduleAtFixedRate(this::update, INTERVAL_MS, INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    /** @param perSecond how many commands to send per second, and 0 to stop */
    record Volume(Integer perSecond) {
    }

    /** @param eventsPerSecond how many events really arrived, which is less than asked when Kafka is behind */
    record Update(int askedPerSecond, int eventsPerSecond, int users, int waiting, Interval interval) {
    }

    @PutMapping("/volume")
    ResponseEntity<?> setVolume(@RequestBody Volume volume) {
        if (volume.perSecond() == null || volume.perSecond() < 0
                || volume.perSecond() > Producers.MAX_PER_SECOND) {
            return ResponseEntity.of(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "perSecond is from 0 to " + Producers.MAX_PER_SECOND)).build();
        }
        producers.setRate(volume.perSecond());
        return ResponseEntity.noContent().build();
    }

    /** Sends an {@link Update} twice a second for as long as the page is open. */
    @GetMapping("/updates")
    ResponseEntity<SseEmitter> updates() {
        var page = new SseEmitter(0L);
        page.onCompletion(() -> pages.remove(page));
        pages.add(page);
        // Without this, nginx would collect the updates instead of passing them on.
        return ResponseEntity.ok().header("X-Accel-Buffering", "no").body(page);
    }

    private void update() {
        long now = System.nanoTime();
        Interval interval = measurements.next();
        long duration = now - lastUpdate;
        // Events arrive in groups, one for each commit. Over two intervals, the rate jumps less.
        int events = interval.events() + (lastInterval == null ? 0 : lastInterval.events());
        int eventsPerSecond = (int) Math.round(events * 1e9 / (duration + lastDuration));
        lastUpdate = now;
        lastInterval = interval;
        lastDuration = duration;
        var update = new Update(
                producers.rate(), eventsPerSecond, producers.users(), producers.waiting(), interval);
        for (SseEmitter page : pages) {
            try {
                page.send(update);
            } catch (IOException | IllegalStateException e) {
                pages.remove(page);
            }
        }
        // Otherwise a forgotten simulation would fill the event log for as long as the server runs.
        if (pages.isEmpty()) {
            producers.setRate(0);
        }
    }

    /** An open page would hold up the shutdown of the web server. */
    @EventListener(ContextClosedEvent.class)
    void close() {
        clock.shutdownNow();
        pages.forEach(SseEmitter::complete);
    }
}
