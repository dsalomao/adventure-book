import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Takes the place of the simulation when it is turned off, and says how to turn it on. */
@Component({
  selector: 'app-simulation-off-page',
  imports: [RouterLink],
  template: `
    <main>
      <h1>The simulation is turned off</h1>
      <p>Stop the game server, and start everything again with the simulation:</p>
      <pre>docker compose -f compose.yaml -f compose.simulation.yaml up --build --wait</pre>
      <p>For a backend that runs without Docker, set <code>SIMULATION_ENABLED=true</code>.</p>
      <p><a routerLink="/">Back to Library</a></p>
    </main>
  `,
  styles: `
    main {
      max-width: 42rem;
      margin: 0 auto;
      padding: 2rem 1rem;
      line-height: 1.6;
    }

    pre {
      padding: 0.75rem 1rem;
      border-radius: 0.5rem;
      background: #f5ebe0;
      white-space: pre-wrap;
    }

    a {
      color: inherit;
    }
  `,
})
export class SimulationOffPage {}
