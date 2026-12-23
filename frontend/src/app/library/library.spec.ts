import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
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

describe('Library', () => {
  let fixture: ComponentFixture<Library>;
  let page: HTMLElement;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    fixture = TestBed.createComponent(Library);
    page = fixture.nativeElement;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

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
