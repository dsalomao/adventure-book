import { Routes } from '@angular/router';
import { AddBookPage } from './add-book/add-book-page';
import { GamePage } from './game/game-page';
import { Library } from './library/library';

export const routes: Routes = [
  { path: '', component: Library },
  { path: 'books/new', component: AddBookPage },
  { path: 'books/:bookId/play', component: GamePage },
  { path: 'games/:gameId', component: GamePage },
  { path: '**', redirectTo: '' },
];
