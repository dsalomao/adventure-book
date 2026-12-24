import { Component, computed, input, signal } from '@angular/core';

export interface Series {
  name: string;
  color: string;
  /** From old to new. Null where nothing was measured. */
  values: readonly (number | null)[];
  /** For something to compare with, such as a target. */
  dashed?: boolean;
}

const WIDTH = 320;
const HEIGHT = 150;
const PLOT = { left: 40, right: 312, top: 8, bottom: 130 };

/** Lines over the last minute, which move to the left as new values arrive. */
@Component({
  selector: 'app-line-chart',
  templateUrl: './line-chart.html',
  styleUrl: './line-chart.css',
})
export class LineChart {
  readonly title = input.required<string>();
  readonly unit = input('');
  readonly series = input.required<readonly Series[]>();
  /** How many values fit in the chart, and how many seconds lie between two of them. */
  readonly capacity = input.required<number>();
  readonly interval = input.required<number>();

  protected readonly viewBox = `0 0 ${WIDTH} ${HEIGHT}`;
  protected readonly plot = PLOT;

  /** Which value the pointer is at, counted back from the newest. It stays at its place in time. */
  protected readonly pointed = signal<number | null>(null);

  protected readonly top = computed(() =>
    roundUp(Math.max(0, ...this.series().flatMap((series) => series.values.map((v) => v ?? 0)))),
  );
  protected readonly ticks = computed(() =>
    [0, 0.5, 1].map((share) => ({ value: share * this.top(), y: this.y(share * this.top()) })),
  );
  protected readonly lines = computed(() =>
    this.series().map((series) => ({ ...series, path: this.path(series.values) })),
  );

  protected readonly reading = computed(() => {
    const age = this.pointed();
    if (age === null) {
      return null;
    }
    const values = this.series().map((series) => ({
      ...series,
      value: series.values.at(-1 - age) ?? null,
    }));
    return { x: this.x(age), secondsAgo: age * this.interval(), values };
  });

  protected readonly span = computed(() => (this.capacity() - 1) * this.interval());

  protected point(event: PointerEvent): void {
    const box = (event.currentTarget as Element).getBoundingClientRect();
    const x = ((event.clientX - box.left) / box.width) * WIDTH;
    const age = Math.round(((PLOT.right - x) / (PLOT.right - PLOT.left)) * (this.capacity() - 1));
    const newest = Math.max(...this.series().map((series) => series.values.length)) - 1;
    this.pointed.set(newest < 0 ? null : Math.min(Math.max(age, 0), newest));
  }

  private path(values: readonly (number | null)[]): string {
    let path = '';
    let connected = false;
    values.forEach((value, index) => {
      if (value !== null) {
        path += `${connected ? 'L' : 'M'}${this.x(values.length - 1 - index)} ${this.y(value)}`;
      }
      connected = value !== null;
    });
    return path;
  }

  private x(age: number): number {
    return PLOT.right - (age / (this.capacity() - 1)) * (PLOT.right - PLOT.left);
  }

  private y(value: number): number {
    return PLOT.bottom - (value / this.top()) * (PLOT.bottom - PLOT.top);
  }
}

/** The next 1, 2, 4 or 10 times a power of ten, so that half of it is a round number too. */
function roundUp(value: number): number {
  const power = 10 ** Math.floor(Math.log10(Math.max(value, 10)));
  return [1, 2, 4, 10].map((step) => step * power).find((top) => top >= value)!;
}
