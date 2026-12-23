export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD';

/** A book as the server lists it. The supplied books lack some details, and those are null. */
export interface Book {
  id: string;
  title: string;
  author: string | null;
  difficulty: Difficulty | null;
  description: string | null;
  genre: string | null;
  duration: string | null;
  tags: string[];
  sectionCount: number | null;
  playable: boolean;
  /** Why the book cannot be played. Empty when it can. */
  problems: string[];
}

export const DIFFICULTIES: readonly { value: Difficulty; label: string }[] = [
  { value: 'EASY', label: 'Easy' },
  { value: 'MEDIUM', label: 'Medium' },
  { value: 'HARD', label: 'Hard' },
];
