import { Book, Difficulty } from './book';

export interface BookFilter {
  search: string;
  genres: ReadonlySet<string>;
  difficulties: ReadonlySet<Difficulty>;
}

/**
 * Keeps the books that contain every search word and match the selected filters. Two genres mean
 * either one, while a genre and a difficulty mean both.
 */
export function filterBooks(books: readonly Book[], filter: BookFilter): Book[] {
  const words = normalize(filter.search).split(/\s+/).filter(Boolean);
  return books.filter((book) => {
    const text = searchableText(book);
    return (
      words.every((word) => text.includes(word)) &&
      isSelected(filter.genres, book.genre) &&
      isSelected(filter.difficulties, book.difficulty)
    );
  });
}

function isSelected<T>(selected: ReadonlySet<T>, value: T | null): boolean {
  return selected.size === 0 || (value !== null && selected.has(value));
}

function searchableText(book: Book): string {
  return normalize(
    [book.title, book.author, book.description, book.genre, ...book.tags].filter(Boolean).join(' '),
  );
}

/** Ignores case and accents, so that "elan" finds "Élan". */
function normalize(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}
