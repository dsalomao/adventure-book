import { Book, Difficulty } from './book';
import { filterBooks } from './book-filter';

function book(id: string, values: Partial<Book> = {}): Book {
  return {
    id,
    title: id,
    author: null,
    difficulty: null,
    description: null,
    genre: null,
    duration: null,
    tags: [],
    sectionCount: null,
    playable: true,
    problems: [],
    ...values,
  };
}

describe('filterBooks', () => {
  const lamp = book('lamp', {
    title: 'The Lamp',
    author: 'Inès Harrow',
    genre: 'Mystery',
    difficulty: 'MEDIUM',
    description: 'A dark lighthouse',
    tags: ['Storm'],
  });
  const caverns = book('caverns', { title: 'The Caverns', genre: 'Fantasy', difficulty: 'EASY' });
  const reef = book('reef', { title: 'The Reef', genre: 'Mystery', difficulty: 'EASY' });
  const broken = book('broken', { playable: false });
  const books = [lamp, caverns, reef, broken];

  function ids(search: string, genres: string[] = [], difficulties: Difficulty[] = []): string[] {
    return filterBooks(books, {
      search,
      genres: new Set(genres),
      difficulties: new Set(difficulties),
    }).map(({ id }) => id);
  }

  it('keeps every book without a search or filter', () => {
    expect(ids('  ')).toEqual(['lamp', 'caverns', 'reef', 'broken']);
  });

  it.each(['LAMP', 'ines', 'lighthouse', 'storm the', 'mystery dark'])(
    'finds a book by its texts with "%s"',
    (search) => {
      expect(ids(search)).toEqual(['lamp']);
    },
  );

  it('needs every search word', () => {
    expect(ids('lamp unknown')).toEqual([]);
  });

  it('widens the list with a second genre and narrows it with a difficulty', () => {
    expect(ids('', ['Mystery'])).toEqual(['lamp', 'reef']);
    expect(ids('', ['Mystery', 'Fantasy'])).toEqual(['lamp', 'caverns', 'reef']);
    expect(ids('', ['Mystery', 'Fantasy'], ['EASY'])).toEqual(['caverns', 'reef']);
  });

  it('combines the search with the filters', () => {
    expect(ids('reef', ['Mystery'], ['EASY'])).toEqual(['reef']);
    expect(ids('lamp', ['Fantasy'])).toEqual([]);
  });
});
