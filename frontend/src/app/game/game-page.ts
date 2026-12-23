import { HttpClient, HttpErrorResponse } from '@angular/common/http';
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
import { Icon } from '../icon';
import { Game } from './game';

interface Command {
  url: string;
  body: { commandId: string } & Record<string, unknown>;
}

/** Starts a game with one book and plays it to its end. */
@Component({
  selector: 'app-game-page',
  imports: [Icon, RouterLink],
  templateUrl: './game-page.html',
  styleUrl: './game-page.css',
})
export class GamePage implements OnInit {
  /** From the address of the page. */
  readonly bookId = input.required<string>();

  protected readonly game = signal<Game | null>(null);
  protected readonly waiting = signal(false);

  /** The command that got no answer. The server may have processed it, so only it can be sent next. */
  protected readonly unanswered = signal<Command | null>(null);

  /** Why the server refused a command. */
  protected readonly refusal = signal<string | null>(null);

  private readonly http = inject(HttpClient);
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
    this.send({
      url: '/api/games',
      body: { commandId: crypto.randomUUID(), bookId: this.bookId() },
    });
  }

  protected choose(game: Game, optionIndex: number, click: MouseEvent): void {
    // The answer can arrive between the two clicks of a double click. The second click would then
    // land on an option of the next section, so only the first one counts.
    if (click.detail > 1 || this.waiting()) {
      return;
    }
    this.send({
      url: `/api/games/${game.id}/choices`,
      body: { commandId: crypto.randomUUID(), moveNumber: game.moveNumber, optionIndex },
    });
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

  /** Sending the same command again is safe, because the server recognises its id. */
  protected send(command: Command): void {
    this.waiting.set(true);
    this.unanswered.set(null);
    this.http
      .post<Game>(command.url, command.body)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (game) => {
          this.waiting.set(false);
          this.game.set(game);
        },
        error: (error: HttpErrorResponse) => {
          this.waiting.set(false);
          if (error.status >= 400 && error.status < 500) {
            this.refusal.set(error.error?.detail ?? 'The game server refused this');
          } else {
            this.unanswered.set(command);
          }
        },
      });
  }
}
