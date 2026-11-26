import { HttpErrorResponse, HttpInterceptorFn, HttpResponse, provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { catchError, tap, throwError } from 'rxjs';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { routes } from './app.routes';

const AUTH_MODE_KEY = 'copilot.authMode';
const LOGIN_AT_KEY = 'copilot.loginRedirectAt';

/**
 * #24/#93: a 401 means there is no session (first visit, logout elsewhere, expiry): go to the public landing page,
 * whose Sign in button starts the right login. Nothing happens on /welcome itself (it is public and expects 401s from
 * /api/me) or on /login. Guarded to once per 10 s, so a broken login cannot loop (also on the :4200 dev server).
 */
const sessionExpired: HttpInterceptorFn = (req, next) =>
  next(req).pipe(
    tap((r) => {
      if (r instanceof HttpResponse && req.url === '/api/me') {
        localStorage.setItem(AUTH_MODE_KEY, (r.body as { authMode?: string } | null)?.authMode ?? '');
      }
    }),
    catchError((e: HttpErrorResponse) => {
      const last = Number(sessionStorage.getItem(LOGIN_AT_KEY) ?? 0);
      const path = window.location.pathname;
      if (e.status === 401 && !path.startsWith('/login') && !path.startsWith('/welcome') && Date.now() - last > 10_000) {
        sessionStorage.setItem(LOGIN_AT_KEY, String(Date.now()));
        window.location.assign('/welcome');
      }
      return throwError(() => e);
    }),
  );

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(withFetch(), withInterceptors([sessionExpired])),
    provideRouter(
      routes,
      withComponentInputBinding(),
      withInMemoryScrolling({ anchorScrolling: 'enabled', scrollPositionRestoration: 'enabled' }),
    ),
  ],
};
