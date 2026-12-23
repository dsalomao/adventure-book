import { Component, computed, input } from '@angular/core';
import { Icon } from '../icon';
import { Book, DIFFICULTIES } from './book';

@Component({
  selector: 'app-book-card',
  imports: [Icon],
  templateUrl: './book-card.html',
  styleUrl: './book-card.css',
})
export class BookCard {
  readonly book = input.required<Book>();

  protected readonly difficulty = computed(() =>
    DIFFICULTIES.find(({ value }) => value === this.book().difficulty),
  );
}
