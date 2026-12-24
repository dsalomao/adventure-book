import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, map, Observable, of } from 'rxjs';

/** Whether the server has the simulation turned on. Unknown when it does not answer. */
@Injectable({ providedIn: 'root' })
export class SimulationStatus {
  private readonly http = inject(HttpClient);

  ask(): Observable<'on' | 'off' | 'unknown'> {
    return this.http.get<{ enabled: boolean }>('/api/simulation').pipe(
      map((status) => (status.enabled ? ('on' as const) : ('off' as const))),
      catchError(() => of('unknown' as const)),
    );
  }
}

/** Without an answer the page opens, and connects as soon as the server is back. */
export const simulationIsNotOff = () =>
  inject(SimulationStatus)
    .ask()
    .pipe(map((status) => status !== 'off'));
