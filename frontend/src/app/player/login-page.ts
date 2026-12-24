import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { switchMap } from 'rxjs';
import { SavedGames } from '../game/saved-games';
import { Icon } from '../icon';
import { Account } from './account';

/** Logs a player in or creates an account, and takes them back to where they came from. */
@Component({
  selector: 'app-login-page',
  imports: [Icon, RouterLink],
  templateUrl: './login-page.html',
  styleUrl: './login-page.css',
})
export class LoginPage {
  /** The page to go to after the login, from the address of this one. */
  readonly returnTo = input<string>();

  protected readonly creating = signal(false);
  protected readonly waiting = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly title = computed(() => (this.creating() ? 'Create an account' : 'Log in'));

  private readonly account = inject(Account);
  private readonly savedGames = inject(SavedGames);
  private readonly router = inject(Router);

  protected switchMode(): void {
    this.creating.update((creating) => !creating);
    this.problem.set(null);
  }

  protected submit(event: Event, name: string, password: string): void {
    // Without this, the browser would load the page again.
    event.preventDefault();
    if (this.waiting()) {
      return;
    }
    this.waiting.set(true);
    this.problem.set(null);
    const credentials = { name, password };
    const entered = this.creating()
      ? this.account.create(credentials)
      : this.account.logIn(credentials);
    entered.pipe(switchMap(() => this.savedGames.moveToAccount())).subscribe({
      next: () => this.router.navigateByUrl(this.returnTo() ?? '/'),
      error: (error: HttpErrorResponse) => {
        this.waiting.set(false);
        const refused = error.status >= 400 && error.status < 500;
        this.problem.set(
          (refused && error.error?.detail) || 'The game server did not answer. Try again',
        );
      },
    });
  }
}
