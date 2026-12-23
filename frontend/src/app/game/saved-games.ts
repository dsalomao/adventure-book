import { Injectable } from '@angular/core';
import { Game } from './game';

const STORAGE_KEY = 'adventure-book.saved-games';

type GameIds = Readonly<Record<string, string>>;

/**
 * Remembers which game this browser can continue in each book. It keeps only the ids: the games
 * themselves are on the server. There are no accounts, so the server cannot tell whose game it is.
 */
@Injectable({ providedIn: 'root' })
export class SavedGames {
  /** Reads the storage each time, because another tab can change it. */
  gameIds(): GameIds {
    try {
      return JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}') ?? {};
    } catch {
      return {};
    }
  }

  /** A game that is over cannot be continued, so it is forgotten. */
  keep(game: Game): void {
    if (game.status === 'IN_PROGRESS') {
      this.store({ ...this.gameIds(), [game.bookId]: game.id });
    } else {
      this.forget(game.id);
    }
  }

  forget(gameId: string): void {
    const others = Object.entries(this.gameIds()).filter(([, id]) => id !== gameId);
    this.store(Object.fromEntries(others));
  }

  private store(gameIds: GameIds): void {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(gameIds));
    } catch {
      // The browser refuses to store anything. The address of the game still leads back to it.
    }
  }
}
