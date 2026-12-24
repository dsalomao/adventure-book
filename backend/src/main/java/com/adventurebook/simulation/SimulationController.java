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
    private final WorkingBackends backends;
    private final List<SseEmitter> pages = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private long lastUpdate = System.nanoTime();
    private Interval lastInterval = Interval.EMPTY;
    private long lastDuration;

    SimulationController(Producers producers, Measurements measurements, WorkingBackends backends) {
        this.producers = producers;
        this.measurements = measurements;
        this.backends = backends;
        clock.scheduleAtFixedRate(this::update, INTERVAL_MS, INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    /** @param perSecond how many commands to send per second, and 0 to stop */
    record Volume(Integer perSecond) {
    }

    /** @param eventsPerSecond how many events really arrived, which is less than asked when Kafka is behind */
    record Update(int askedPerSecond, int eventsPerSecond, int users, int waiting,
            List<BackendShare> backends, Interval interval) {
    }

    /** @param partitions how many partitions of the games it processes, and 0 while it gets ready */
    record BackendShare(int number, int partitions, int eventsPerSecond) {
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
        // Events arrive in groups, one for each commit. Over two intervals, the rate jumps less.
        double seconds = (now - lastUpdate + lastDuration) / 1e9;
        // The events of a game are in the partition with the same number as its commands.
        List<BackendShare> shares = backends.now().stream()
                .map(backend -> new BackendShare(backend.number(), backend.partitions().size(),
                        (int) Math.round(backend.partitions().stream()
                                .mapToInt(partition -> interval.from(partition) + lastInterval.from(partition))
                                .sum() / seconds)))
                .toList();
        var update = new Update(producers.rate(),
                (int) Math.round((interval.events() + lastInterval.events()) / seconds),
                producers.users(), producers.waiting(), shares, interval);
        lastDuration = now - lastUpdate;
        lastUpdate = now;
        lastInterval = interval;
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
