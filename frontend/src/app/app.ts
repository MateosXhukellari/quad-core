import { DatePipe } from '@angular/common';
import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { MetaStore, ToastStore } from './meta.store';

const THEME_KEY = 'copilot.theme';

/** Page chrome: skip link, dark header with navigation, as-of date and AI mode, the toast live region and the footer. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, DatePipe],
  host: { '(document:keydown)': 'onKey($event)' },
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
            {{ m.aiOnline ? 'Live · ' + m.aiModel : 'Offline · fixtures' }}
          </span>
        </div>
      }
      <div class="header-tools">
        <button type="button" class="icon-btn" (click)="toggleTheme()" [attr.aria-pressed]="dark()" aria-label="Dark theme">
          <svg viewBox="0 0 20 20" aria-hidden="true"><path d="M16.5 12.2A7 7 0 0 1 7.8 3.5a7 7 0 1 0 8.7 8.7Z" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"/></svg>
        </button>
        <button type="button" class="icon-btn" (click)="openShortcuts()" aria-haspopup="dialog" aria-label="Keyboard shortcuts" aria-keyshortcuts="?">
          <svg viewBox="0 0 20 20" aria-hidden="true"><rect x="2" y="5" width="16" height="10" rx="2" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="M5 8.5h1M8 8.5h1M11 8.5h1M14 8.5h1M6 11.5h8" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>
        </button>
      </div>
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
    <dialog #shortcuts class="dialog" aria-labelledby="shortcuts-h">
      <form method="dialog">
        <h2 id="shortcuts-h">Keyboard shortcuts</h2>
        <dl class="shortcuts">
          <dt><kbd class="key">/</kbd></dt><dd>Search cases on the dashboard</dd>
          <dt><kbd class="key">?</kbd></dt><dd>Show this list</dd>
          <dt><kbd class="key">Esc</kbd></dt><dd>Close the evidence panel or a dialog; focus returns where you were</dd>
          <dt><kbd class="key">Tab</kbd></dt><dd>Move through cases, citations and actions; <kbd class="key">Enter</kbd> opens the focused one</dd>
          <dt><kbd class="key">Tab</kbd></dt><dd>On any page, the first Tab offers “Skip to main content”</dd>
        </dl>
        <div class="dialog-actions"><button type="submit" class="btn">Close</button></div>
      </form>
    </dialog>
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
  private readonly shortcuts = viewChild.required<ElementRef<HTMLDialogElement>>('shortcuts');
  constructor() {
    // A new page (not a filter or #fragment change): move focus to <main> so keyboard and screen-reader users start
    // at the content instead of on <body> where the clicked link used to be.
    let lastPath: string | null = null;
    inject(Router)
      .events.pipe(filter((e): e is NavigationEnd => e instanceof NavigationEnd), takeUntilDestroyed())
      .subscribe((e) => {
        const path = e.urlAfterRedirects.split(/[?#]/)[0];
        if (lastPath !== null && path !== lastPath) {
          document.getElementById('main')?.focus({ preventScroll: true });
        }
        lastPath = path;
      });
  }

  /** Opt-in dark theme; index.html applies the saved choice before first paint. */
  protected readonly dark = signal(document.documentElement.dataset['theme'] === 'dark');

  protected toggleTheme(): void {
    const dark = !this.dark();
    this.dark.set(dark);
    document.documentElement.dataset['theme'] = dark ? 'dark' : 'light';
    localStorage.setItem(THEME_KEY, dark ? 'dark' : 'light');
  }

  protected openShortcuts(): void {
    const d = this.shortcuts().nativeElement;
    if (!d.open && !document.querySelector('dialog[open]')) {
      d.showModal();
    }
  }

  /** "?" opens the shortcut list, unless the user is typing. */
  protected onKey(e: KeyboardEvent): void {
    const t = e.target as HTMLElement;
    if (e.key === '?' && !e.ctrlKey && !e.metaKey && !t.closest('input, textarea, select, [contenteditable]')) {
      e.preventDefault();
      this.openShortcuts();
    }
  }

  /** A plain #main link would resolve against <base href="/"> and leave the page, so focus main directly. */
  protected skip(event: Event): void {
    event.preventDefault();
    document.getElementById('main')?.focus();
  }
}
