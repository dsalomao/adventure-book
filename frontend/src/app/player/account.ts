import { HttpClient, HttpInterceptorFn, HttpStatusCode } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { catchError, map, Observable, of, tap, throwError } from 'rxjs';

/** A player who is logged in. */
export interface Player {
  name: string;
}

export interface Credentials {
  name: string;
  password: string;
}

/** Who plays in this browser. The server keeps the login, and this only remembers what it said. */
@Injectable({ providedIn: 'root' })
export class Account {
  private readonly http = inject(HttpClient);
  private readonly current = signal<Player | null>(null);

  /** Null for a guest. */
  readonly player = this.current.asReadonly();

  /** Asks the server who is logged in. Without an answer the player is a guest, who can still play. */
  load(): Observable<unknown> {
    return this.http.get<Player | null>('/api/player').pipe(
      catchError(() => of(null)),
      tap((player) => this.current.set(player)),
    );
  }

  logIn(credentials: Credentials): Observable<Player> {
    return this.enter('/api/login', credentials);
  }

  /** Creates an account and logs in with it. */
  create(credentials: Credentials): Observable<Player> {
    return this.enter('/api/players', credentials);
  }

  logOut(): Observable<void> {
    return this.http.post('/api/logout', null).pipe(
      tap(() => this.current.set(null)),
      map(() => undefined),
    );
  }

  /** The login ends by itself after a while, and when the server restarts. */
  expire(): void {
    this.current.set(null);
  }

  private enter(url: string, credentials: Credentials): Observable<Player> {
    return this.http.post<Player>(url, credentials).pipe(tap((player) => this.current.set(player)));
  }
}

/** The server answers 401 when a request needs a login and there is none. */
export const expireLogin: HttpInterceptorFn = (request, next) => {
  const account = inject(Account);
  return next(request).pipe(
    catchError((error) => {
      if (error.status === HttpStatusCode.Unauthorized) {
        account.expire();
      }
      return throwError(() => error);
    }),
  );
};
