import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

@Component({
  imports: [RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  /** The server answers with an error status when it cannot reach Kafka. */
  protected readonly health = httpResource<{ status: string }>(() => '/api/health');
}
