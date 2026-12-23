import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Game } from './game';
import { GamePage } from './game-page';

const STARTED: Game = {
  id: 'game-1',
  bookId: 'lamp',
  bookTitle: 'The Lamp',
  health: 10,
  maxHealth: 10,
  moveNumber: 0,
  status: 'IN_PROGRESS',
  consequence: null,
  text: 'The door swings.',
  options: ['Climb', 'Knock'],
};
const MOVED: Game = { ...STARTED, moveNumber: 1, text: 'The stairs stop.', options: ['Jump'] };
const CHOICES_URL = '/api/games/game-1/choices';

describe('GamePage', () => {
  let fixture: ComponentFixture<GamePage>;
  let page: HTMLElement;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    fixture = TestBed.createComponent(GamePage);
    fixture.componentRef.setInput('bookId', 'lamp');
    page = fixture.nativeElement;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function answer(request: TestRequest, game: Game): Promise<void> {
    request.flush(game);
    await fixture.whenStable();
  }

  async function fail(request: TestRequest, status: number, body: object | null = null) {
    request.flush(body, { status, statusText: 'Failed' });
    await fixture.whenStable();
  }

  async function start(): Promise<void> {
    await answer(http.expectOne('/api/games'), STARTED);
  }

  function button(name: string): HTMLButtonElement {
    const found = [...page.querySelectorAll('button')].find((candidate) =>
      candidate.textContent.includes(name),
    );
    if (!found) {
      throw new Error(`There is no button "${name}"`);
    }
    return found;
  }

  it('starts a game with the book and shows its first section', async () => {
    const request = http.expectOne('/api/games');
    expect(request.request.body).toEqual({ commandId: expect.any(String), bookId: 'lamp' });
    await answer(request, STARTED);

    expect(page.querySelector('h1')!.textContent).toContain('The Lamp');
    expect(page.textContent).toContain('The door swings.');
    expect(page.querySelectorAll('ol button')).toHaveLength(2);
  });

  it('sends the chosen option with the move number and shows the next section', async () => {
    await start();

    button('Knock').click();
    const request = http.expectOne(CHOICES_URL);
    expect(request.request.body).toEqual({
      commandId: expect.any(String),
      moveNumber: 0,
      optionIndex: 1,
    });
    await answer(request, MOVED);

    expect(page.textContent).toContain('The stairs stop.');
    expect(page.textContent).not.toContain('Knock');
    expect(button('Jump').disabled).toBe(false);
  });

  it('shows the health and what a choice did to it, until the next choice', async () => {
    await start();
    expect(page.querySelector('.health')!.textContent).toContain('10 / 10');
    expect(page.querySelector('.consequence')).toBeNull();

    button('Climb').click();
    const consequence = { text: 'Your knee hits the edge.', healthChange: -4 };
    await answer(http.expectOne(CHOICES_URL), { ...MOVED, health: 6, consequence });

    expect(page.querySelector('.health')!.textContent).toContain('6 / 10');
    expect(page.querySelector('.consequence')!.textContent).toContain('Your knee hits the edge.');
    expect(page.querySelector('.consequence')!.textContent).toContain('You lose 4 health');
    expect(page.textContent).toContain('The stairs stop.');

    button('Jump').click();
    await answer(http.expectOne(CHOICES_URL), { ...MOVED, health: 6, moveNumber: 2 });

    expect(page.querySelector('.consequence')).toBeNull();
  });

  it.each([
    [3, 'You gain 3 health'],
    [0, 'Health unchanged'],
  ])('describes a health change of %i', async (healthChange, description) => {
    await start();
    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), {
      ...MOVED,
      consequence: { text: 'The soup is hot.', healthChange },
    });

    expect(page.querySelector('.consequence strong')!.textContent).toBe(description);
  });

  it('tells a player who died why, and not the section they already read', async () => {
    await start();
    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), {
      ...STARTED,
      health: 0,
      moveNumber: 1,
      status: 'LOST',
      options: [],
      consequence: { text: 'You fall.', healthChange: -10 },
    });

    expect(page.querySelector('.health')!.textContent).toContain('0 / 10');
    expect(page.querySelector('.consequence')!.textContent).toContain('You fall.');
    expect(page.querySelector('.consequence')!.textContent).toContain('and have none left');
    expect(page.querySelector('.end h2')!.textContent).toBe('You did not survive');
    expect(page.textContent).not.toContain('The door swings.');
  });

  it('sends one choice when the player clicks again before the answer', async () => {
    await start();

    button('Climb').click();
    button('Knock').click();

    await answer(http.expectOne(CHOICES_URL), MOVED);
  });

  it('ignores the second click of a double click, also when the next section is already there', async () => {
    await start();
    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), MOVED);

    button('Jump').dispatchEvent(new MouseEvent('click', { detail: 2 }));

    http.expectNone(CHOICES_URL);
  });

  it('starts the same game again when the first try got no answer', async () => {
    const first = http.expectOne('/api/games');
    await fail(first, 503);

    button('Try again').click();
    const retry = http.expectOne('/api/games');
    expect(retry.request.body).toEqual(first.request.body);
    await answer(retry, STARTED);

    expect(page.querySelector('[role=alert]')).toBeNull();
    expect(page.textContent).toContain('The door swings.');
  });

  it('allows only the same choice again when it got no answer', async () => {
    await start();
    button('Climb').click();
    const first = http.expectOne(CHOICES_URL);
    await fail(first, 503);

    expect(button('Knock').disabled).toBe(true);
    button('Try again').click();
    const retry = http.expectOne(CHOICES_URL);
    expect(retry.request.body).toEqual(first.request.body);
    await answer(retry, MOVED);

    expect(page.textContent).toContain('The stairs stop.');
  });

  it('uses a new command id for each choice', async () => {
    await start();
    button('Climb').click();
    const first = http.expectOne(CHOICES_URL);
    await answer(first, MOVED);

    button('Jump').click();
    const second = http.expectOne(CHOICES_URL);

    expect(second.request.body.commandId).not.toBe(first.request.body.commandId);
  });

  it('says why the server refused and does not offer to try again', async () => {
    await fail(http.expectOne('/api/games'), 404, { detail: 'There is no such book' });

    expect(page.querySelector('[role=alert]')!.textContent).toContain('There is no such book.');
    expect(page.querySelector('button')).toBeNull();
  });

  it.each([
    ['WON', 'The End'],
    ['LOST', 'You did not survive'],
  ] as const)('ends a game that is %s', async (status, title) => {
    await start();
    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), { ...MOVED, status, options: [] });

    expect(page.querySelector('.end h2')!.textContent).toBe(title);
    expect(page.querySelector('button')).toBeNull();
  });
});
