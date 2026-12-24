import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Game } from '../game/game';
import { SavedGames } from '../game/saved-games';
import { Account } from './account';
import { LoginPage } from './login-page';

const GAME: Game = {
  id: 'game-1',
  guest: true,
  bookId: 'lamp',
  bookTitle: 'The Lamp',
  health: 10,
  maxHealth: 10,
  moveNumber: 1,
  status: 'IN_PROGRESS',
  consequence: null,
  text: 'The stairs stop.',
  options: ['Jump'],
};

describe('LoginPage', () => {
  let fixture: ComponentFixture<LoginPage>;
  let page: HTMLElement;
  let http: HttpTestingController;
  let savedGames: SavedGames;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    savedGames = TestBed.inject(SavedGames);
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fixture = TestBed.createComponent(LoginPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  function submit(): void {
    page.querySelector<HTMLInputElement>('#name')!.value = 'ines';
    page.querySelector<HTMLInputElement>('#password')!.value = 'gull rock';
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
  }

  function openedPage(): unknown {
    return vi.mocked(TestBed.inject(Router).navigateByUrl).mock.lastCall?.[0];
  }

  it('logs in and goes back to the page the player came from', () => {
    fixture.componentRef.setInput('returnTo', '/games/game-9');
    submit();
    const request = http.expectOne('/api/login');
    expect(request.request.body).toEqual({ name: 'ines', password: 'gull rock' });
    request.flush({ name: 'ines' });

    expect(TestBed.inject(Account).player()).toEqual({ name: 'ines' });
    expect(openedPage()).toBe('/games/game-9');
  });

  it('creates an account', async () => {
    page.querySelector<HTMLButtonElement>('.switch')!.click();
    await fixture.whenStable();
    expect(page.querySelector('h1')!.textContent).toBe('Create an account');

    submit();
    http.expectOne('/api/players').flush({ name: 'ines' });

    expect(openedPage()).toBe('/');
  });

  it('says why the login was refused and stays', async () => {
    submit();
    const detail = 'The name or the password is wrong';
    http.expectOne('/api/login').flush({ detail }, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')!.textContent).toContain(detail);
    expect(openedPage()).toBeUndefined();

    submit();
    http.expectOne('/api/login').flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('did not answer');
  });

  it('moves the games of the guest to the account, but never replaces one there', () => {
    savedGames.keep(GAME);
    savedGames.keep({ ...GAME, id: 'game-2', bookId: 'reef' });
    submit();
    http.expectOne('/api/login').flush({ name: 'ines' });
    http.expectOne('/api/games').flush({ reef: 'players-game' });
    expect(openedPage()).toBeUndefined();

    http.expectOne('/api/games/game-1/save').flush({ ...GAME, guest: false });

    expect(savedGames.gameIds()).toEqual({ reef: 'game-2' });
    expect(openedPage()).toBe('/');
  });

  it('logs in also when a game cannot be moved, and keeps it for the guest', () => {
    savedGames.keep(GAME);
    submit();
    http.expectOne('/api/login').flush({ name: 'ines' });
    http.expectOne('/api/games').flush({});
    http
      .expectOne('/api/games/game-1/save')
      .flush(null, { status: 503, statusText: 'Unavailable' });

    expect(savedGames.gameIds()).toEqual({ lamp: 'game-1' });
    expect(openedPage()).toBe('/');
  });
});
