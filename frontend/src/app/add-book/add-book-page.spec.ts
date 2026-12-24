import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AddBookPage } from './add-book-page';

const BOOK = { id: 'abc', title: 'The Added One' };

describe('AddBookPage', () => {
  let fixture: ComponentFixture<AddBookPage>;
  let page: HTMLElement;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AddBookPage);
    page = fixture.nativeElement;
    await fixture.whenStable();
  });

  afterEach(() => http.verify());

  async function choose(content: string, name = 'book.json'): Promise<void> {
    const input = page.querySelector('input')!;
    const files = [new File([content], name)];
    Object.defineProperty(input, 'files', { value: files, configurable: true });
    input.dispatchEvent(new Event('change'));
    // Reading the file is not something that Angular waits for.
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.textContent).toContain(name);
    });
  }

  function addButton(): HTMLButtonElement | null {
    return page.querySelector('button');
  }

  async function add(): Promise<TestRequest> {
    addButton()!.click();
    await fixture.whenStable();
    return http.expectOne('/api/books');
  }

  async function answer(request: TestRequest, body: object | null, status: number): Promise<void> {
    request.flush(body, { status, statusText: 'Status' });
    await fixture.whenStable();
  }

  function alert(): string {
    return page.querySelector('[role=alert]')!.textContent;
  }

  it('sends the file as it is and links to the added book', async () => {
    expect(addButton()).toBeNull();
    await choose('{ "title": "Élan" }');

    const request = await add();
    expect(request.request.headers.get('Content-Type')).toBe('application/json');
    expect(await request.request.body.text()).toBe('{ "title": "Élan" }');
    expect(addButton()!.disabled).toBe(true);
    await answer(request, BOOK, 201);

    expect(page.querySelector('[role=status]')!.textContent).toContain('is in the library');
    const links = [...page.querySelectorAll('[role=status] a')];
    expect(links.map((link) => link.getAttribute('href'))).toEqual(['/books/abc/play', '/']);
    expect(addButton()).toBeNull();
  });

  it('says when the book was already there', async () => {
    await choose('{}');
    await answer(await add(), BOOK, 200);

    expect(page.querySelector('[role=status]')!.textContent).toContain(
      'was already in the library',
    );
  });

  it('shows every problem of a refused book until another file is chosen', async () => {
    await choose('{}', 'broken.json');
    await answer(await add(), { problems: ['No beginning', 'No ending'] }, 422);

    expect(alert()).toContain('broken.json was not added');
    expect([...page.querySelectorAll('[role=alert] li')].map((item) => item.textContent)).toEqual([
      'No beginning',
      'No ending',
    ]);

    await choose('{}', 'fixed.json');
    expect(alert().trim()).toBe('');
    expect(addButton()!.disabled).toBe(false);
  });

  it('keeps the file for another try when the server does not answer', async () => {
    await choose('{ "title": "Same" }');
    await answer(await add(), null, 503);
    expect(alert()).toContain('You can safely try again');

    const again = await add();
    expect(await again.request.body.text()).toBe('{ "title": "Same" }');
    await answer(again, BOOK, 201);
    expect(alert().trim()).toBe('');
  });

  it('does not send a file that is too large', async () => {
    await choose('x'.repeat(512 * 1024 + 1), 'large.json');

    expect(alert()).toContain('larger than 512 KB');
    expect(addButton()).toBeNull();
  });
});
