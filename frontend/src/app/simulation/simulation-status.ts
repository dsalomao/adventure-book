import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of, shareReplay } from 'rxjs';

/** Whether the server has the simulation turned on. Without an answer there is no simulation. */
@Injectable({ providedIn: 'root' })
export class SimulationStatus {
  /** Asks once, because the setting changes only when the server restarts. */
  readonly enabled: Observable<boolean> = inject(HttpClient)
    .get<{ enabled: boolean }>('/api/simulation')
    .pipe(
      map((status) => status.enabled),
      catchError(() => of(false)),
      shareReplay(1),
    );
}

export const simulationEnabled = () => inject(SimulationStatus).enabled;
