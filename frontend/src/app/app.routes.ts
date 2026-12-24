import { Routes } from '@angular/router';
import { GamePage } from './game/game-page';
import { Library } from './library/library';
import { LoginPage } from './player/login-page';

export const routes: Routes = [
  { path: '', component: Library },
  { path: 'books/:bookId/play', component: GamePage },
  { path: 'games/:gameId', component: GamePage },
  { path: 'login', component: LoginPage },
  { path: '**', redirectTo: '' },
];
