import { Location } from '@angular/common';
import { HttpClient, HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import {
  afterRenderEffect,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  input,
  OnInit,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, Observable, throwError } from 'rxjs';
import { Icon } from '../icon';
import { Account } from '../player/account';
import { Game } from './game';
import { SavedGames } from './saved-games';

/** Plays a game to its end: a new one with a book, or a saved one from where it was left. */
@Component({
  selector: 'app-game-page',
  imports: [Icon, RouterLink],
  templateUrl: './game-page.html',
  styleUrl: './game-page.css',
})
export class GamePage implements OnInit {
  /** From the address of the page, which has one of the two. */
  readonly bookId = input<string>();
  readonly gameId = input<string>();

  protected readonly game = signal<Game | null>(null);

  /** What the page is waiting for, in words for the player. Null when it is not waiting. */
  protected readonly waiting = signal<string | null>(null);

  /**
   * Sends the request that got no answer again. The server may have processed it, so nothing else
   * can be sent until it is answered.
   */
  protected readonly retry = signal<(() => void) | null>(null);

  /** Why the server refused a request. */
  protected readonly refusal = signal<string | null>(null);

  /** Whether the game is another player's, or this player's login has ended. */
  protected readonly needsLogin = signal(false);

  /** Whether the server confirmed that it has the game as the page shows it. Null when not asked. */
  protected readonly saved = signal<boolean | null>(null);

  private readonly http = inject(HttpClient);
  private readonly location = inject(Location);
  private readonly savedGames = inject(SavedGames);
  private readonly account = inject(Account);
  private readonly destroyRef = inject(DestroyRef);
  private readonly story = viewChild<ElementRef<HTMLElement>>('story');

  constructor() {
    // Takes the player, and a screen reader, back to the top of each new section.
    afterRenderEffect(() => {
      if (this.game()) {
        this.story()?.nativeElement.focus();
      }
    });
  }

  ngOnInit(): void {
    const gameId = this.gameId();
    if (gameId) {
      this.load(gameId);
    } else {
      this.start();
    }
  }

  protected choose(game: Game, optionIndex: number, click: MouseEvent): void {
    // The answer can arrive between the two clicks of a double click. The second click would then
    // land on an option of the next section, so only the first one counts.
    if (click.detail > 1 || this.waiting()) {
      return;
    }
    const url = `/api/games/${game.id}/choices`;
    const body = { commandId: crypto.randomUUID(), moveNumber: game.moveNumber, optionIndex };
    this.request(this.http.post<Game>(url, body), 'Turning the page…', (moved) => this.show(moved));
  }

  /** Shows a game as the server has it. */
  protected load(gameId: string): void {
    this.request(this.read(gameId), 'Opening the book…', (game) => this.show(game));
  }

  /**
   * The server stores every choice before it answers. So for a guest this only reads the game back,
   * to say that it is saved only when it is. For a player it also makes this the game to continue.
   */
  protected save(game: Game): void {
    if (this.waiting()) {
      return;
    }
    this.request(
      this.account.player() ? this.saveToAccount(game.id) : this.read(game.id),
      'Saving…',
      (stored) => {
        // It can be ahead when the game is also open in another tab, or have become the player's.
        if (stored.moveNumber > game.moveNumber || stored.guest !== game.guest) {
          this.show(stored);
        }
        this.savedGames.keep(stored);
        this.saved.set(stored.moveNumber >= game.moveNumber);
      },
      // The player can go on with the game, because nothing was sent that could change it.
      () => this.saved.set(false),
    );
  }

  protected describe(healthChange: number, health: number): string {
    if (healthChange === 0) {
      return 'Health unchanged';
    }
    if (healthChange > 0) {
      return `You gain ${healthChange} health`;
    }
    const loss = `You lose ${-healthChange} health`;
    return health === 0 ? `${loss} and have none left` : loss;
  }

  private start(): void {
    const body = { commandId: crypto.randomUUID(), bookId: this.bookId() };
    this.request(this.http.post<Game>('/api/games', body), 'Opening the book…', (game) => {
      // From here on, reloading the page or coming back to it opens this game and starts no other.
      this.location.replaceState(`/games/${game.id}`, '', this.location.getState());
      this.show(game);
    });
  }

  private saveToAccount(gameId: string): Observable<Game> {
    const url = `/api/games/${gameId}/save`;
    return this.http.post<Game>(url, { commandId: crypto.randomUUID() }).pipe(
      // The login has ended, so this is a guest now.
      catchError((error: HttpErrorResponse) =>
        error.status === HttpStatusCode.Unauthorized ? this.read(gameId) : throwError(() => error),
      ),
    );
  }

  private read(gameId: string): Observable<Game> {
    return this.http.get<Game>(`/api/games/${encodeURIComponent(gameId)}`);
  }

  private show(game: Game): void {
    this.game.set(game);
    // Starting over must not cost the player an earlier game before the first choice is made.
    if (game.moveNumber > 0) {
      this.savedGames.keep(game);
    }
  }

  /** Sending the same command again is safe, because the server recognises its id. */
  private request(
    request: Observable<Game>,
    waitingFor: string,
    onAnswer: (game: Game) => void,
    onNoAnswer = () => this.retry.set(() => this.request(request, waitingFor, onAnswer)),
  ): void {
    this.waiting.set(waitingFor);
    this.retry.set(null);
    this.refusal.set(null);
    this.needsLogin.set(false);
    this.saved.set(null);
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (game) => {
        this.waiting.set(null);
        onAnswer(game);
      },
      error: (error: HttpErrorResponse) => {
        this.waiting.set(null);
        if (error.status >= 400 && error.status < 500) {
          this.refuse(error);
        } else {
          onNoAnswer();
        }
      },
    });
  }

  private refuse(error: HttpErrorResponse): void {
    const gameId = this.game()?.id ?? this.gameId();
    if (error.error?.reason === 'UNKNOWN_GAME' && gameId) {
      this.savedGames.forget(gameId);
    }
    if (error.error?.reason === 'NOT_YOUR_GAME') {
      this.needsLogin.set(true);
      // The login can have ended since the page asked who is playing.
      this.account.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
    }
    this.refusal.set(error.error?.detail ?? 'The game server refused this');
  }
}
