import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app.routes';
import { SimulationLink } from './simulation-link';
import { SimulationPage, Update } from './simulation-page';

/** Stands in for the connection to the server, which the test environment does not have. */
class FakeEventSource {
  static readonly CLOSED = 2;
  static last: FakeEventSource;
  readyState = 1;
  onmessage: (message: { data: string }) => void = () => {};
  onerror: () => void = () => {};
  closed = false;

  constructor(readonly url: string) {
    FakeEventSource.last = this;
  }

  close(): void {
    this.closed = true;
  }
}

function update(askedPerSecond: number, events = 0, shown = events): Update {
  return {
    askedPerSecond,
    eventsPerSecond: events * 2,
    users: 7,
    waiting: 3,
    backends: [{ number: 1, partitions: 3, eventsPerSecond: events * 2 }],
    interval: {
      events,
      gamesFinished: events > 0 ? 1 : 0,
      shown: Array.from({ length: shown }, (_, i) => ({ user: `User ${i + 1}`, what: 'won' })),
      medianMillis: events > 0 ? 120 : null,
      slowestMillis: events > 0 ? 180 : null,
      notAnswered: 0,
    },
  };
}

describe('Simulation', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    vi.stubGlobal('EventSource', FakeEventSource);
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter(routes)],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
  });

  describe('link', () => {
    async function linkWhen(enabled: boolean): Promise<Element | null> {
      const fixture = TestBed.createComponent(SimulationLink);
      fixture.detectChanges();
      http.expectOne('/api/simulation').flush({ enabled });
      await fixture.whenStable();
      return fixture.nativeElement.querySelector('a');
    }

    it('is there when the simulation is on', async () => {
      expect((await linkWhen(true))!.getAttribute('href')).toBe('/simulation');
    });

    it('is not there when the simulation is off', async () => {
      expect(await linkWhen(false)).toBeNull();
    });
  });

  describe('address', () => {
    async function open(answer: (request: TestRequest) => void): Promise<string> {
      const harness = await RouterTestingHarness.create();
      const opened = harness.navigateByUrl('/simulation');
      answer(await vi.waitFor(() => http.expectOne('/api/simulation')));
      await opened;
      return harness.routeNativeElement!.querySelector('h1')!.textContent;
    }

    beforeEach(() => {
      // The first page of the test is the library, which is not what this is about.
      TestBed.inject(Router).resetConfig(routes.filter((route) => route.path === 'simulation'));
    });

    it('opens the simulation when it is on', async () => {
      expect(await open((request) => request.flush({ enabled: true }))).toBe('Simulation');
    });

    it('says how to turn it on when it is off', async () => {
      expect(await open((request) => request.flush({ enabled: false }))).toContain('turned off');
    });

    it('opens the simulation when the server is not there yet', async () => {
      const away = { status: 502, statusText: 'Bad Gateway' };
      expect(await open((request) => request.flush(null, away))).toBe('Simulation');
    });
  });

  describe('page', () => {
    let fixture: ComponentFixture<SimulationPage>;
    let page: HTMLElement;

    beforeEach(async () => {
      fixture = TestBed.createComponent(SimulationPage);
      page = fixture.nativeElement;
      await fixture.whenStable();
    });

    async function receive(next: Update): Promise<void> {
      FakeEventSource.last.onmessage({ data: JSON.stringify(next) });
      await fixture.whenStable();
    }

    async function expectVolume(perSecond: number, status = 204): Promise<void> {
      const request = await vi.waitFor(() => http.expectOne('/api/simulation/volume'));
      expect(request.request.method).toBe('PUT');
      expect(request.request.body).toEqual({ perSecond });
      request.flush(null, { status, statusText: 'Status' });
      await fixture.whenStable();
    }

    function button(): HTMLButtonElement {
      return page.querySelector('button')!;
    }

    async function slideTo(step: number): Promise<void> {
      const slider = page.querySelector('input')!;
      slider.value = String(step);
      slider.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    }

    it('starts, changes the volume while it runs, and stops', async () => {
      await receive(update(0));
      await slideTo(5);
      expect(page.querySelector('output')!.textContent).toContain('50');

      button().click();
      await expectVolume(50);
      await receive(update(50));
      expect(button().textContent).toContain('Stop');

      // Dragging passes several steps, and only the last one is sent.
      await slideTo(6);
      await slideTo(9);
      await expectVolume(1000);

      button().click();
      await expectVolume(0);
      await receive(update(0));
      expect(button().textContent).toContain('Simulate');
    });

    it('changes the volume right after the start, before the server has sent an update', async () => {
      await receive(update(0));
      button().click();
      await expectVolume(20);
      expect(button().textContent).toContain('Stop');

      await slideTo(13);
      await expectVolume(5000);
    });

    it('does not take an update from before the start for a stop', async () => {
      await receive(update(0));
      button().click();
      await receive(update(0));

      await slideTo(13);
      await expectVolume(5000);
      await receive(update(5000));
      expect(button().textContent).toContain('Stop');
    });

    it('does not start again when the slider moves right after the stop', async () => {
      await receive(update(20));
      button().click();
      await expectVolume(0);

      await slideTo(13);
      // Longer than the page waits before it sends a change.
      await new Promise((resolve) => setTimeout(resolve, 200));
      http.expectNone('/api/simulation/volume');
      expect(button().textContent).toContain('Simulate');
    });

    it('follows the server again when another page stops the simulation', async () => {
      await receive(update(0));
      button().click();
      await expectVolume(20);
      await receive(update(20));

      await receive(update(0));
      expect(button().textContent).toContain('Simulate');
    });

    it('shows single events, and one number for all the others', async () => {
      await receive(update(1000, 500, 2));

      const bubbles = [...page.querySelectorAll('.bubble')].map((bubble) => bubble.textContent);
      expect(bubbles).toEqual(['+1 User 1 won', '+1 User 2 won', '+498 more events']);
      expect(page.querySelector('dl')!.textContent).toContain('500');

      page.querySelector('.bubble')!.dispatchEvent(new Event('animationend'));
      await fixture.whenStable();
      expect(page.querySelectorAll('.bubble')).toHaveLength(2);
    });

    it('shows what each backend does, also while one gets ready and after one stopped', async () => {
      const chart = () => page.querySelectorAll('app-line-chart')[1].textContent;
      await receive({
        ...update(1000, 400),
        backends: [
          { number: 1, partitions: 3, eventsPerSecond: 800 },
          { number: 2, partitions: 0, eventsPerSecond: 0 },
        ],
      });
      expect(page.querySelector('dl')!.textContent).toMatch(/Backends at work\s*1/);
      expect(chart()).toContain('Backend 1 (3 partitions)');
      expect(chart()).toContain('Backend 2 (getting ready)');

      await receive({
        ...update(1000, 400),
        backends: [{ number: 2, partitions: 3, eventsPerSecond: 700 }],
      });
      expect(chart()).toContain('Backend 1 (stopped)');
      expect(chart()).toContain('700');
    });

    it('takes over the volume of a simulation that is already running', async () => {
      await receive(update(2000));

      expect(page.querySelector('output')!.textContent).toContain('2,000');
      expect(button().textContent).toContain('Stop');
    });

    it('says when the connection is lost or a change is refused', async () => {
      await receive(update(0));
      FakeEventSource.last.onerror();
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')!.textContent).toContain('No connection');

      await receive(update(0));
      expect(page.querySelector('[role=alert]')).toBeNull();

      button().click();
      await expectVolume(20, 503);
      expect(page.querySelector('[role=alert]')!.textContent).toContain('did not accept');
      expect(button().textContent).toContain('Simulate');
    });

    it('connects again after the browser has given up', async () => {
      const first = FakeEventSource.last;
      first.readyState = FakeEventSource.CLOSED;
      first.onerror();
      await vi.waitFor(() => expect(FakeEventSource.last).not.toBe(first), { timeout: 4000 });

      await receive(update(0));
      expect(page.querySelector('[role=alert]')).toBeNull();
    });

    it('closes the connection when the page is left', () => {
      fixture.destroy();

      expect(FakeEventSource.last.closed).toBe(true);
    });
  });
});
