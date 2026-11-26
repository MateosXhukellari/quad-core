import { HttpErrorResponse, HttpInterceptorFn, HttpResponse, provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { catchError, tap, throwError } from 'rxjs';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { routes } from './app.routes';

const AUTH_MODE_KEY = 'copilot.authMode';
const LOGIN_AT_KEY = 'copilot.loginRedirectAt';

/**
 * #24: a 401 means there is no session (first visit, logout elsewhere, expiry): go to the server's login. Reloading
 * instead loops forever on the :4200 dev server, which serves index.html without asking Spring. Keycloak mode goes
 * straight to the OIDC entry point; local mode (or a mode not seen yet) to /login, which in Keycloak mode is Spring's
 * page with the Keycloak link. Guarded: never from /login, and at most once per 10 s, so a broken login cannot loop.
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
      if (e.status === 401 && !window.location.pathname.startsWith('/login') && Date.now() - last > 10_000) {
        sessionStorage.setItem(LOGIN_AT_KEY, String(Date.now()));
        window.location.assign(localStorage.getItem(AUTH_MODE_KEY) === 'Keycloak' ? '/oauth2/authorization/keycloak' : '/login');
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
