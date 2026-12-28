import { HttpClient } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { auditTime, catchError, concatMap, map, of, Subject } from 'rxjs';
import { Icon } from '../icon';
import { LineChart, Series } from './line-chart';

/** What the server sends twice a second. */
export interface Update {
  askedPerSecond: number;
  eventsPerSecond: number;
  users: number;
  waiting: number;
  /** The backends that process games. One without partitions is still getting ready. */
  backends: { number: number; partitions: number; eventsPerSecond: number }[];
  interval: {
    events: number;
    gamesFinished: number;
    /** Only a few of the events, however many there were. */
    shown: { user: string; what: string }[];
    medianMillis: number | null;
    slowestMillis: number | null;
    notAnswered: number;
  };
}

interface Bubble {
  id: number;
  text: string;
  lane: number;
  delay: number;
}

const INTERVAL_SECONDS = 0.5;
/** One minute of updates. */
const HISTORY = 121;
const RECONNECT_MS = 2000;
const LANES = 4;
const MAX_BUBBLES = 60;
/** Steps instead of an even scale, because both 5 and 5,000 per second are worth seeing. */
const VOLUMES = [1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 3000, 4000, 5000];

const AMBER = '#a8641a';
const BLUE = '#2a78d6';
const GREY = '#75655c';
/** For the backends 1 to 4. With three partitions, at most three can work at the same time. */
const BACKEND_COLORS = [AMBER, BLUE, '#0f8a6d', '#b5479b'];

/** Lets many simulated users play at once, and shows what arrives in Kafka. */
@Component({
  selector: 'app-simulation-page',
  imports: [Icon, LineChart, RouterLink],
  templateUrl: './simulation-page.html',
  styleUrl: './simulation-page.css',
})
export class SimulationPage {
  private readonly http = inject(HttpClient);

  protected readonly historyLength = HISTORY;
  protected readonly intervalSeconds = INTERVAL_SECONDS;
  protected readonly lastStep = VOLUMES.length - 1;

  protected readonly step = signal(VOLUMES.indexOf(20));
  protected readonly volume = computed(() => VOLUMES[this.step()]);

  protected readonly history = signal<readonly Update[]>([]);
  protected readonly latest = computed(() => this.history().at(-1));
  /** The last change made on this page, until an update from the server can include it. */
  private readonly change = signal<{ perSecond: number; accepted: boolean } | null>(null);
  /** Otherwise the server decides: another page can start or stop the same simulation. */
  protected readonly running = computed(
    () => (this.change()?.perSecond ?? this.latest()?.askedPerSecond ?? 0) > 0,
  );
  protected readonly totals = signal({ events: 0, gamesFinished: 0, notAnswered: 0 });

  protected readonly bubbles = signal<readonly Bubble[]>([]);
  private nextBubble = 0;

  protected readonly disconnected = signal(false);
  protected readonly refused = signal(false);
  private updates?: EventSource;
  private reconnect?: ReturnType<typeof setTimeout>;
  private readonly volumeChanges = new Subject<number>();

  protected readonly eventsPerSecond = computed<Series[]>(() => [
    {
      name: 'asked for',
      color: GREY,
      dashed: true,
      values: this.history().map((u) => u.askedPerSecond),
    },
    {
      name: 'events in Kafka',
      color: AMBER,
      values: this.history().map((u) => u.eventsPerSecond),
    },
  ]);
  protected readonly answerTimes = computed<Series[]>(() => [
    {
      name: 'half of them',
      color: AMBER,
      values: this.history().map((u) => u.interval.medianMillis),
    },
    { name: '95%', color: BLUE, values: this.history().map((u) => u.interval.slowestMillis) },
  ]);
  protected readonly waiting = computed<Series[]>(() => [
    { name: 'commands', color: AMBER, values: this.history().map((u) => u.waiting) },
  ]);
  protected readonly backends = computed<Series[]>(() => {
    const numbers = new Set(this.history().flatMap((u) => u.backends.map((b) => b.number)));
    const now = this.latest()?.backends ?? [];
    return [...numbers]
      .sort((a, b) => a - b)
      .map((number) => ({
        name: `Backend ${number} (${describe(now.find((b) => b.number === number)?.partitions)})`,
        color: BACKEND_COLORS[number - 1] ?? GREY,
        values: this.history().map(
          (u) => u.backends.find((b) => b.number === number)?.eventsPerSecond ?? null,
        ),
      }));
  });
  protected readonly working = computed(
    () => (this.latest()?.backends ?? []).filter((backend) => backend.partitions > 0).length,
  );
  /** One row for every five seconds, for those who cannot use the charts. */
  protected readonly rows = computed(() =>
    [...this.history()].reverse().filter((_, index) => index % 10 === 0),
  );

  constructor() {
    this.connect();
    inject(DestroyRef).onDestroy(() => {
      this.updates?.close();
      clearTimeout(this.reconnect);
    });

    this.volumeChanges
      .pipe(
        // A slider that is dragged changes many times. One after the other, so that the last one wins.
        auditTime(100),
        concatMap((perSecond) =>
          this.http.put('/api/simulation/volume', { perSecond }).pipe(
            map(() => ({ perSecond, refused: false })),
            catchError(() => of({ perSecond, refused: true })),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ perSecond, refused }) => {
        this.refused.set(refused);
        // An answer to an earlier change says nothing about the last one.
        if (this.change()?.perSecond === perSecond) {
          this.change.set(refused ? null : { perSecond, accepted: true });
        }
      });
  }

  protected startOrStop(): void {
    this.changeVolume(this.running() ? 0 : this.volume());
  }

  protected setStep(step: number): void {
    this.step.set(step);
    if (this.running()) {
      this.changeVolume(this.volume());
    }
  }

  private changeVolume(perSecond: number): void {
    this.change.set({ perSecond, accepted: false });
    this.volumeChanges.next(perSecond);
  }

  protected remove(bubble: Bubble): void {
    this.bubbles.update((bubbles) => bubbles.filter((other) => other !== bubble));
  }

  private connect(): void {
    const updates = new EventSource('/api/simulation/updates');
    this.updates = updates;
    updates.onmessage = (message) => this.show(JSON.parse(message.data));
    updates.onerror = () => {
      this.disconnected.set(true);
      // The browser gives up when the web server answers that the game server is away.
      if (updates.readyState === EventSource.CLOSED) {
        this.reconnect = setTimeout(() => this.connect(), RECONNECT_MS);
      }
    };
  }

  private show(update: Update): void {
    const { interval } = update;
    // A page that is opened, or was away, while a simulation runs starts from its volume.
    if (!this.latest() && VOLUMES.includes(update.askedPerSecond)) {
      this.step.set(VOLUMES.indexOf(update.askedPerSecond));
    }
    // An update that was sent before the server had the change still has the old volume.
    if (this.change()?.accepted) {
      this.change.set(null);
    }
    this.disconnected.set(false);
    this.history.update((history) => [...history, update].slice(-HISTORY));
    this.totals.update((totals) => ({
      events: totals.events + interval.events,
      gamesFinished: totals.gamesFinished + interval.gamesFinished,
      notAnswered: totals.notAnswered + interval.notAnswered,
    }));

    const texts = interval.shown.map(({ user, what }) => `+1 ${user} ${what}`);
    const others = interval.events - interval.shown.length;
    if (others > 0) {
      texts.push(`+${others.toLocaleString('en')} more events`);
    }
    const added = texts.map((text, index) => {
      const id = this.nextBubble++;
      return { id, text, lane: id % LANES, delay: (index / texts.length) * INTERVAL_SECONDS };
    });
    this.bubbles.update((bubbles) => [...bubbles, ...added].slice(-MAX_BUBBLES));
  }
}

function describe(partitions: number | undefined): string {
  switch (partitions) {
    case undefined:
      return 'stopped';
    case 0:
      return 'getting ready';
    case 1:
      return '1 partition';
    default:
      return `${partitions} partitions`;
  }
}
