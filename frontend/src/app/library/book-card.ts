import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Icon } from '../icon';
import { Book, DIFFICULTIES } from './book';

@Component({
  selector: 'app-book-card',
  imports: [Icon, RouterLink],
  templateUrl: './book-card.html',
  styleUrl: './book-card.css',
})
export class BookCard {
  readonly book = input.required<Book>();

  /** The game that the player can continue in this book. */
  readonly savedGameId = input<string>();

  protected readonly difficulty = computed(() =>
    DIFFICULTIES.find(({ value }) => value === this.book().difficulty),
  );
}
