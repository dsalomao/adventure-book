import { Routes } from '@angular/router';
import { AddBookPage } from './add-book/add-book-page';
import { GamePage } from './game/game-page';
import { Library } from './library/library';
import { LoginPage } from './player/login-page';
import { simulationEnabled } from './simulation/simulation-status';

export const routes: Routes = [
  { path: '', component: Library },
  { path: 'books/new', component: AddBookPage },
  { path: 'books/:bookId/play', component: GamePage },
  { path: 'games/:gameId', component: GamePage },
  { path: 'login', component: LoginPage },
  {
    path: 'simulation',
    // With the simulation off, this address leads to the library like any unknown one.
    canMatch: [simulationEnabled],
    loadComponent: () => import('./simulation/simulation-page').then((file) => file.SimulationPage),
  },
  { path: '**', redirectTo: '' },
];
