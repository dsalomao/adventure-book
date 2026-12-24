import { Routes } from '@angular/router';
import { AddBookPage } from './add-book/add-book-page';
import { GamePage } from './game/game-page';
import { Library } from './library/library';
import { LoginPage } from './player/login-page';
import { simulationIsNotOff } from './simulation/simulation-status';

export const routes: Routes = [
  { path: '', component: Library },
  { path: 'books/new', component: AddBookPage },
  { path: 'books/:bookId/play', component: GamePage },
  { path: 'games/:gameId', component: GamePage },
  { path: 'login', component: LoginPage },
  {
    path: 'simulation',
    canMatch: [simulationIsNotOff],
    loadComponent: () => import('./simulation/simulation-page').then((file) => file.SimulationPage),
  },
  {
    path: 'simulation',
    loadComponent: () =>
      import('./simulation/simulation-off-page').then((file) => file.SimulationOffPage),
  },
  { path: '**', redirectTo: '' },
];
