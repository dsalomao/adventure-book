import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Account } from './account';

/** Shows who is playing, with the way in or out. */
@Component({
  selector: 'app-account-bar',
  imports: [RouterLink],
  template: `
    @if (account.player(); as player) {
      <span>Playing as {{ player.name }}</span>
      <button type="button" (click)="logOut()">Log out</button>
      @if (failed()) {
        <span role="alert">You are still logged in. Try again.</span>
      }
    } @else {
      <span>Playing as a guest</span>
      <a routerLink="/login">Log in</a>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      justify-content: end;
      gap: 0.25rem 0.75rem;
      font-size: 0.875rem;
    }

    a,
    button {
      padding: 0;
      border: 0;
      background: none;
      color: inherit;
      font: inherit;
      text-decoration: underline;
      cursor: pointer;
    }

    a:focus-visible,
    button:focus-visible {
      outline: 2px solid currentColor;
      outline-offset: 2px;
    }
  `,
})
export class AccountBar {
  protected readonly account = inject(Account);
  protected readonly failed = signal(false);

  protected logOut(): void {
    this.failed.set(false);
    this.account.logOut().subscribe({ error: () => this.failed.set(true) });
  }
}
