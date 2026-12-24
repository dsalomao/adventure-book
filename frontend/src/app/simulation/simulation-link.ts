import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { SimulationStatus } from './simulation-status';

/** The way to the simulation, on every page but its own. Shows nothing when it is turned off. */
@Component({
  selector: 'app-simulation-link',
  imports: [RouterLink, RouterLinkActive],
  template: `
    @if (status() === 'on') {
      <a routerLink="/simulation" routerLinkActive="here">Simulation</a>
    }
  `,
  styles: `
    a {
      position: fixed;
      right: 1rem;
      bottom: 1rem;
      padding: 0.5rem 1rem;
      border-radius: 1.25rem;
      background: #5e4b43;
      color: #faf8f5;
      font-size: 0.875rem;
      text-decoration: none;
      box-shadow: 0 1px 4px rgb(0 0 0 / 30%);
    }

    a:hover {
      text-decoration: underline;
    }

    a:focus-visible {
      outline: 2px solid #a8641a;
      outline-offset: 2px;
    }

    .here {
      display: none;
    }
  `,
})
export class SimulationLink {
  protected readonly status = toSignal(inject(SimulationStatus).ask());
}
