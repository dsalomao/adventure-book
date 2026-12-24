import { Location } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Game } from './game';
import { GamePage } from './game-page';
import { Account, expireLogin } from '../player/account';
import { SavedGames } from './saved-games';

const STARTED: Game = {
  id: 'game-1',
  guest: true,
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
const GAME_URL = '/api/games/game-1';
const CHOICES_URL = `${GAME_URL}/choices`;

describe('GamePage', () => {
  let fixture: ComponentFixture<GamePage>;
  let page: HTMLElement;
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([expireLogin])),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    open('bookId', 'lamp');
  });

  function open(parameter: 'bookId' | 'gameId', value: string): void {
    fixture = TestBed.createComponent(GamePage);
    fixture.componentRef.setInput(parameter, value);
    page = fixture.nativeElement;
    fixture.detectChanges();
  }

  /** Leaves the page that starts a game and opens the address of a saved one. */
  async function reopen(): Promise<TestRequest> {
    await start();
    fixture.destroy();
    open('gameId', 'game-1');
    return http.expectOne({ method: 'GET', url: GAME_URL });
  }

  function savedGameIds() {
    return TestBed.inject(SavedGames).gameIds();
  }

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

  it('gives a new game an address of its own, so that a reload opens it again', async () => {
    await start();

    expect(TestBed.inject(Location).path()).toBe('/games/game-1');
  });

  it('continues a saved game with its health and last consequence', async () => {
    const consequence = { text: 'Your knee hits the edge.', healthChange: -4 };
    await answer(await reopen(), { ...MOVED, health: 6, consequence });

    expect(page.querySelector('.health')!.textContent).toContain('6 / 10');
    expect(page.querySelector('.consequence')!.textContent).toContain('Your knee hits the edge.');
    button('Jump').click();
    expect(http.expectOne(CHOICES_URL).request.body.moveNumber).toBe(1);
  });

  it('tries again to open a saved game that got no answer', async () => {
    await fail(await reopen(), 503);

    button('Try again').click();
    await answer(http.expectOne(GAME_URL), MOVED);

    expect(page.textContent).toContain('The stairs stop.');
  });

  it('forgets a saved game that the server does not have', async () => {
    TestBed.inject(SavedGames).keep(MOVED);
    await fail(await reopen(), 404, { detail: 'There is no such game', reason: 'UNKNOWN_GAME' });

    expect(page.querySelector('[role=alert]')!.textContent).toContain('There is no such game.');
    expect(savedGameIds()).toEqual({});
  });

  it('keeps an earlier game until the first choice in a new one, and none after the end', async () => {
    TestBed.inject(SavedGames).keep({ ...MOVED, id: 'earlier' });
    await start();
    expect(savedGameIds()).toEqual({ lamp: 'earlier' });

    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), MOVED);
    expect(savedGameIds()).toEqual({ lamp: 'game-1' });

    button('Jump').click();
    await answer(http.expectOne(CHOICES_URL), { ...MOVED, moveNumber: 2, status: 'WON' });
    expect(savedGameIds()).toEqual({});
  });

  it('says that the progress is saved once the server confirms it', async () => {
    await start();
    button('Save Progress').click();
    expect(page.textContent).not.toContain('is saved');
    await answer(http.expectOne(GAME_URL), STARTED);

    expect(page.textContent).toContain('Your progress is saved in this browser.');
    expect(page.querySelector('.saved a')!.getAttribute('href')).toBe(
      '/login?returnTo=%2Fgames%2Fgame-1',
    );
    expect(savedGameIds()).toEqual({ lamp: 'game-1' });

    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), MOVED);
    expect(page.textContent).not.toContain('is saved');
  });

  it('does not claim that the progress is saved without a confirmation', async () => {
    await start();
    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), MOVED);

    button('Save Progress').click();
    await answer(http.expectOne(GAME_URL), STARTED);
    expect(page.textContent).toContain('did not confirm');
    expect(page.textContent).toContain('The stairs stop.');

    button('Save Progress').click();
    await fail(http.expectOne(GAME_URL), 503);
    expect(page.textContent).toContain('did not confirm');
    expect(button('Jump').disabled).toBe(false);
  });

  function logIn(): void {
    TestBed.inject(Account).logIn({ name: 'ines', password: 'secret' }).subscribe();
    http.expectOne('/api/login').flush({ name: 'ines' });
  }

  it('saves the game of a player on the server and not in the browser', async () => {
    logIn();
    const started = { ...STARTED, guest: false };
    await answer(http.expectOne('/api/games'), started);

    button('Save Progress').click();
    const save = http.expectOne(`${GAME_URL}/save`);
    expect(save.request.body).toEqual({ commandId: expect.any(String) });
    await answer(save, started);
    expect(page.textContent).toContain('Your progress is saved to your account.');

    button('Climb').click();
    await answer(http.expectOne(CHOICES_URL), { ...MOVED, guest: false });
    expect(savedGameIds()).toEqual({});
  });

  it('keeps a game in the browser when the login has ended without the page knowing', async () => {
    logIn();
    await start();

    button('Save Progress').click();
    await fail(http.expectOne(`${GAME_URL}/save`), 401);
    await answer(http.expectOne(GAME_URL), STARTED);

    expect(page.textContent).toContain('Your progress is saved in this browser.');
    expect(savedGameIds()).toEqual({ lamp: 'game-1' });
    expect(TestBed.inject(Account).player()).toBeNull();
  });

  it('asks to log in for a game that belongs to a player', async () => {
    const detail = 'This game belongs to a player who is not logged in here';
    await fail(await reopen(), 403, { detail, reason: 'NOT_YOUR_GAME' });
    http.expectOne('/api/player').flush(null);
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')!.textContent).toContain(detail);
    expect(page.querySelector('[role=alert] a')!.getAttribute('href')).toBe(
      '/login?returnTo=%2Fgames%2Fgame-1',
    );
  });

  it('catches up with a game that moved on in another tab', async () => {
    await start();
    button('Climb').click();
    await fail(http.expectOne(CHOICES_URL), 409, { detail: 'This choice is not for the move' });

    button('Show where the game is now').click();
    await answer(http.expectOne(GAME_URL), MOVED);

    expect(page.querySelector('[role=alert]')).toBeNull();
    expect(button('Jump').disabled).toBe(false);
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
