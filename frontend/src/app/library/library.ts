import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal, WritableSignal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { GameIds, SavedGames } from '../game/saved-games';
import { Icon } from '../icon';
import { Account } from '../player/account';
import { AccountBar } from '../player/account-bar';
import { Book, DIFFICULTIES, Difficulty } from './book';
import { BookCard } from './book-card';
import { filterBooks } from './book-filter';

/** The home page: presents the game and lists the books. */
@Component({
  selector: 'app-library',
  imports: [AccountBar, BookCard, Icon, RouterLink],
  templateUrl: './library.html',
  styleUrl: './library.css',
})
export class Library {
  private readonly account = inject(Account);
  private readonly savedGames = inject(SavedGames);

  protected readonly difficulties = DIFFICULTIES;
  protected readonly books = httpResource<Book[]>(() => '/api/books');

  /** The server knows the games of a player, and only this browser those of a guest. */
  protected readonly playersGames = httpResource<GameIds>(() =>
    this.account.player() ? '/api/games' : undefined,
  );
  protected readonly savedGameIds = computed<GameIds>(() => {
    if (!this.account.player()) {
      return this.savedGames.gameIds();
    }
    return this.playersGames.hasValue() ? this.playersGames.value() : {};
  });

  protected readonly search = signal('');
  protected readonly selectedGenres = signal<ReadonlySet<string>>(new Set());
  protected readonly selectedDifficulties = signal<ReadonlySet<Difficulty>>(new Set());

  /** Reading the value of a failed request throws, so the page uses this instead. */
  private readonly loadedBooks = computed(() => (this.books.hasValue() ? this.books.value() : []));

  protected readonly playableCount = computed(
    () => this.loadedBooks().filter((book) => book.playable).length,
  );

  protected readonly genres = computed(() => {
    const genres = this.loadedBooks().flatMap((book) => book.genre ?? []);
    return [...new Set(genres)].sort();
  });

  protected readonly visibleBooks = computed(() =>
    filterBooks(this.loadedBooks(), {
      search: this.search(),
      genres: this.selectedGenres(),
      difficulties: this.selectedDifficulties(),
    }),
  );

  protected toggle<T>(selection: WritableSignal<ReadonlySet<T>>, value: T): void {
    selection.update((selected) => {
      const next = new Set(selected);
      if (!next.delete(value)) {
        next.add(value);
      }
      return next;
    });
  }

  protected clear(): void {
    this.search.set('');
    this.selectedGenres.set(new Set());
    this.selectedDifficulties.set(new Set());
  }
}
