import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, defaultIfEmpty, forkJoin, map, Observable, of, switchMap, tap } from 'rxjs';
import { Game } from './game';

const STORAGE_KEY = 'adventure-book.saved-games';

/** The id of the game to continue in each book, by book id. */
export type GameIds = Readonly<Record<string, string>>;

/**
 * Remembers which game a guest can continue in each book. It keeps only the ids: the games
 * themselves are on the server. The server does this itself for a player with an account.
 */
@Injectable({ providedIn: 'root' })
export class SavedGames {
  private readonly http = inject(HttpClient);

  /** Reads the storage each time, because another tab can change it. */
  gameIds(): GameIds {
    try {
      return JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}') ?? {};
    } catch {
      return {};
    }
  }

  /** A game that is over cannot be continued, and a player's game is not for the next guest here. */
  keep(game: Game): void {
    if (game.guest && game.status === 'IN_PROGRESS') {
      this.store({ ...this.gameIds(), [game.bookId]: game.id });
    } else {
      this.forget(game.id);
    }
  }

  forget(gameId: string): void {
    const others = Object.entries(this.gameIds()).filter(([, id]) => id !== gameId);
    this.store(Object.fromEntries(others));
  }

  /**
   * Gives the guest's games to the player who just logged in. A book in which the account already
   * has a game is left out, because that game would be lost. What cannot be moved stays here, and
   * never stands in the way of the login.
   */
  moveToAccount(): Observable<void> {
    const guests = Object.entries(this.gameIds());
    if (guests.length === 0) {
      return of(undefined);
    }
    return this.http.get<GameIds>('/api/games').pipe(
      switchMap((players) =>
        forkJoin(
          guests
            .filter(([bookId]) => !(bookId in players))
            .map(([, gameId]) => this.moveOne(gameId)),
        ).pipe(defaultIfEmpty([])),
      ),
      catchError(() => of([])),
      map(() => undefined),
    );
  }

  private moveOne(gameId: string): Observable<unknown> {
    const body = { commandId: crypto.randomUUID() };
    return this.http.post<Game>(`/api/games/${encodeURIComponent(gameId)}/save`, body).pipe(
      tap((game) => this.keep(game)),
      catchError(() => of(null)),
    );
  }

  private store(gameIds: GameIds): void {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(gameIds));
    } catch {
      // The browser refuses to store anything. The address of the game still leads back to it.
    }
  }
}
