import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { SimulationLink } from './simulation/simulation-link';

@Component({
  imports: [RouterOutlet, SimulationLink],
  selector: 'app-root',
  template: '<router-outlet /><app-simulation-link />',
})
export class App {}
