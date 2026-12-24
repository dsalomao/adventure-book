import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Game } from '../game/game';
import { SavedGames } from '../game/saved-games';
import { Account } from '../player/account';
import { Book } from './book';
import { Library } from './library';

const LAMP: Book = {
  id: 'lamp',
  title: 'The Lamp',
  author: 'Ines Harrow',
  difficulty: 'MEDIUM',
  description: 'The lighthouse is dark.',
  genre: 'Mystery',
  duration: '5-10 min',
  tags: ['Storm'],
  sectionCount: 14,
  playable: true,
  problems: [],
};

const BROKEN: Book = {
  id: 'broken',
  title: 'Broken',
  author: null,
  difficulty: null,
  description: null,
  genre: null,
  duration: null,
  tags: [],
  sectionCount: null,
  playable: false,
  problems: ['The file is empty'],
};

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

describe('Library', () => {
  let fixture: ComponentFixture<Library>;
  let page: HTMLElement;
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    open();
  });

  function open(): void {
    fixture = TestBed.createComponent(Library);
    page = fixture.nativeElement;
    fixture.detectChanges();
  }

  async function load(books: Book[] = [LAMP, BROKEN]): Promise<void> {
    http.expectOne('/api/books').flush(books);
    await fixture.whenStable();
  }

  function titles(): string[] {
    return [...page.querySelectorAll('h3')].map((title) => title.textContent);
  }

  function button(name: string): HTMLButtonElement {
    const found = [...page.querySelectorAll('button')].find(
      (candidate) => candidate.textContent.trim() === name,
    );
    if (!found) {
      throw new Error(`There is no button "${name}"`);
    }
    return found;
  }

  async function click(name: string): Promise<void> {
    button(name).click();
    await fixture.whenStable();
  }

  async function search(text: string): Promise<void> {
    const box = page.querySelector('input')!;
    box.value = text;
    box.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  it('says that it is loading until the books arrive', () => {
    expect(page.textContent).toContain('Loading the books');
  });

  it('shows the details of a playable book', async () => {
    await load([LAMP]);

    const card = page.querySelector('article')!.textContent;
    for (const text of ['by Ines Harrow', 'is dark', 'Medium', 'Mystery', '5-10 min', 'Storm']) {
      expect(card).toContain(text);
    }
    expect(card).toContain('14 chapters');
    expect(page.querySelector('article a')!.getAttribute('href')).toBe('/books/lamp/play');
  });

  it('offers to continue a saved game or to start over', async () => {
    await load();
    fixture.destroy();
    TestBed.inject(SavedGames).keep({ ...GAME, bookId: 'lamp' });
    // A book that broke after the game was saved.
    TestBed.inject(SavedGames).keep({ ...GAME, bookId: 'broken' });
    open();
    await load();

    const links = [...page.querySelectorAll('article a')];
    expect(links.map((link) => [link.textContent.trim(), link.getAttribute('href')])).toEqual([
      ['Continue Quest', '/games/game-1'],
      ['Start over', '/books/lamp/play'],
    ]);
  });

  async function openAsPlayer(): Promise<void> {
    await load();
    TestBed.inject(SavedGames).keep({ ...GAME, id: 'guests-game' });
    fixture.destroy();
    TestBed.inject(Account).logIn({ name: 'ines', password: 'secret' }).subscribe();
    http.expectOne('/api/login').flush({ name: 'ines' });
    open();
    http.expectOne('/api/books').flush([LAMP]);
    TestBed.tick();
  }

  function continueLink(): string | null | undefined {
    return page.querySelector('article a.begin')?.getAttribute('href');
  }

  it('continues the games of the account, and those of the browser after the logout', async () => {
    await openAsPlayer();
    // Not shown yet, because a saved game would look lost until the answer arrives.
    expect(page.querySelector('article')).toBeNull();
    http.expectOne('/api/games').flush({ lamp: 'players-game' });
    await fixture.whenStable();

    expect(page.querySelector('header')!.textContent).toContain('Playing as ines');
    expect(continueLink()).toBe('/games/players-game');

    await click('Log out');
    http.expectOne('/api/logout').flush(null);
    await fixture.whenStable();

    expect(page.querySelector('header')!.textContent).toContain('Playing as a guest');
    expect(continueLink()).toBe('/games/guests-game');
  });

  it('says when the games of the account cannot be loaded', async () => {
    await openAsPlayer();
    http.expectOne('/api/games').flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')!.textContent).toContain('Your saved games');
    expect(titles()).toEqual(['The Lamp']);

    button('Try again').click();
    TestBed.tick();
    http.expectOne('/api/games').flush({ lamp: 'players-game' });
    await fixture.whenStable();
    expect(continueLink()).toBe('/games/players-game');
  });

  it('says why a book cannot be played and leaves out what is unknown', async () => {
    await load([BROKEN]);

    const card = page.querySelector('article')!.textContent;
    expect(card).toContain('The file is empty');
    for (const text of ['by', 'chapter', 'Begin Quest', 'null']) {
      expect(card.replace('cannot be played', '')).not.toContain(text);
    }
  });

  it('counts only the playable books as available', async () => {
    await load();

    expect(page.querySelector('header')!.textContent).toContain('1 Epic Adventure Available');
  });

  it('filters while the player types and shows everything again', async () => {
    await load();

    await search('lamp');
    expect(titles()).toEqual(['The Lamp']);

    await search('dragons');
    expect(titles()).toEqual([]);
    expect(page.textContent).toContain('No adventure matches');

    await click('Show all books');
    expect(titles()).toEqual(['The Lamp', 'Broken']);
    expect(page.querySelector('input')!.value).toBe('');
  });

  it('switches a genre and a difficulty filter on and off', async () => {
    await load();

    for (const name of ['Mystery', 'Medium']) {
      await click(name);
      expect(button(name).getAttribute('aria-pressed')).toBe('true');
      expect(titles()).toEqual(['The Lamp']);

      await click(name);
      expect(button(name).getAttribute('aria-pressed')).toBe('false');
      expect(titles()).toEqual(['The Lamp', 'Broken']);
    }
  });

  it('offers to try again when the books cannot be loaded', async () => {
    http.expectOne('/api/books').flush(null, { status: 502, statusText: 'Bad Gateway' });
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('could not be loaded');

    button('Try again').click();
    TestBed.tick();
    await load();

    expect(titles()).toEqual(['The Lamp', 'Broken']);
  });
});
