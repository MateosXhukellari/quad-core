import { DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MetaStore, ToastStore } from './meta.store';

/** Page chrome: skip link, dark header with navigation, as-of date and AI mode, the toast live region and the footer. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, DatePipe],
  template: `
    <a class="skip-link" href="#main" (click)="skip($event)">Skip to main content</a>
    <header class="app-header">
      <a class="brand" routerLink="/">
        <svg class="brand-mark" viewBox="0 0 24 24" aria-hidden="true">
          <rect x="2" y="15" width="5" height="6" rx="1" fill="currentColor" opacity=".45" />
          <rect x="9.5" y="9" width="5" height="12" rx="1" fill="currentColor" opacity=".7" />
          <rect x="17" y="3" width="5" height="18" rx="1" fill="currentColor" />
        </svg>
        Readiness Copilot
      </a>
      <nav class="app-nav" aria-label="Main">
        <a routerLink="/" routerLinkActive="active" ariaCurrentWhenActive="page"
           [routerLinkActiveOptions]="{ paths: 'exact', queryParams: 'ignored', fragment: 'ignored', matrixParams: 'ignored' }">Dashboard</a>
        <a routerLink="/actions" routerLinkActive="active" ariaCurrentWhenActive="page">Next actions</a>
        <a routerLink="/audit" routerLinkActive="active" ariaCurrentWhenActive="page">Audit log</a>
      </nav>
      @if (store.meta(); as m) {
        <div class="header-meta">
          <span>As of <strong><time [attr.datetime]="m.referenceDate">{{ m.referenceDate | date: 'd MMM y' }}</time></strong></span>
          @if (store.dataQuality()?.clean) { <span>Input data <strong>OK</strong></span> }
          <span class="mode-badge" [class.live]="m.aiOnline" [title]="m.aiReason" data-testid="ai-mode">
            <span class="mode-dot" aria-hidden="true"></span>
            <span class="sr-only">AI mode:</span>
            {{ m.aiOnline ? 'Live · Claude' : 'Offline · fixtures' }}
          </span>
        </div>
      }
    </header>
    @if (store.dataQuality(); as dq) {
      @if (!dq.clean) {
        <div class="dq-banner" role="status">
          <strong>Input data: {{ dq.problemCount }} problem(s).</strong>
          <span>{{ dq.casesLoaded }} tracker rows and {{ dq.evidenceLoaded }} evidence items loaded; some rows may be incomplete.</span>
          <a href="/data-quality">See the problems</a>
        </div>
      }
    }
    <main id="main" class="page" tabindex="-1">
      <router-outlet />
    </main>
    <footer class="app-footer">
      The AI suggests; you decide. The official readiness status changes only through your decision, and the tracker is
      never changed automatically. Every claim cites its evidence.
    </footer>
    <div class="toasts" role="status" aria-live="polite">
      @for (t of toasts.toasts(); track t.id) {
        <p class="toast" [class.toast-error]="t.tone === 'error'">
          <span>{{ t.text }}</span>
          <button type="button" class="toast-close" (click)="toasts.dismiss(t.id)" aria-label="Dismiss message">✕</button>
        </p>
      }
    </div>
  `,
})
export class App {
  protected readonly store = inject(MetaStore);
  protected readonly toasts = inject(ToastStore);

  /** A plain #main link would resolve against <base href="/"> and leave the page, so focus main directly. */
  protected skip(event: Event): void {
    event.preventDefault();
    document.getElementById('main')?.focus();
  }
}
