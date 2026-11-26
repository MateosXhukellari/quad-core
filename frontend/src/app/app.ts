import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MetaStore, ToastStore } from './meta.store';

/** Page chrome: top bar with navigation, the "as-of" date and the AI-mode badge. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <header class="topbar">
      <a class="brand" routerLink="/">Onboarding Readiness Copilot</a>
      <nav class="nav">
        <a routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{ paths: 'exact', queryParams: 'ignored', fragment: 'ignored', matrixParams: 'ignored' }">Dashboard</a>
        <a routerLink="/actions" routerLinkActive="active">Next actions</a>
        <a routerLink="/audit" routerLinkActive="active">Audit log</a>
      </nav>
      @if (store.meta(); as m) {
        <div class="topbar-meta">
          <span class="asof">As of <strong>{{ m.referenceDate }}</strong></span>
          <span class="ai-badge" [class.ai-online]="m.aiOnline" [class.ai-offline]="!m.aiOnline"
                [title]="m.aiReason" data-testid="ai-mode">
            AI <strong>{{ m.aiMode }}</strong>
            <small>{{ m.aiOnline ? m.aiModel : 'fixtures' }}</small>
          </span>
        </div>
      }
    </header>
    @if (store.dataQuality(); as dq) {
      <div class="dq-banner" [class.dq-ok]="dq.clean" [class.dq-warn]="!dq.clean" role="status">
        <strong>{{ dq.clean ? 'Input data: OK' : 'Input data: ' + dq.problemCount + ' problem(s)' }}</strong>
        <span> · {{ dq.casesLoaded }} tracker rows, {{ dq.evidenceLoaded }} evidence items loaded.</span>
        @if (!dq.clean) { <a href="/data-quality">See details</a> }
      </div>
    }
    <main class="page">
      <router-outlet />
    </main>
    <footer class="footer">
      Suggestions only. The official readiness status changes only through a coordinator decision.
      Every claim cites its evidence.
    </footer>
    <div class="toasts" role="status" aria-live="polite">
      @for (t of toasts.toasts(); track t.id) {
        <p class="toast" [class.toast-error]="t.tone === 'error'">{{ t.text }}
          <button type="button" class="toast-close" (click)="toasts.dismiss(t.id)" aria-label="Dismiss">✕</button></p>
      }
    </div>
  `,
})
export class App {
  protected readonly store = inject(MetaStore);
  protected readonly toasts = inject(ToastStore);
}
