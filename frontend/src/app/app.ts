import { DatePipe } from '@angular/common';
import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { LucideBell, LucideCircleQuestionMark, LucideHistory, LucideLayoutDashboard, LucideListTodo, LucideMenu, LucideMoon, LucidePresentation, LucideSearch, LucideSun, LucideX } from '@lucide/angular';
import { filter } from 'rxjs';
import { Api } from './api';
import { DecideStore, MetaStore, ToastStore, initials } from './meta.store';
import { InboxStore } from './role-dashboards/coordinator/inbox-store';
import { LiveBadge } from './role-dashboards/live-badge';

const THEME_KEY = 'copilot.theme';

/**
 * Page chrome: a navy sidebar (demo profile, navigation, AI mode), a white top bar (case search, the dataset's
 * "today", attention bell, shortcuts, theme), the toast live region and the footer. The profile shows the logged-in
 * person (Keycloak or the local fallback, #24) with their role badge and a Log out button.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, DatePipe, LiveBadge, LucideBell, LucideCircleQuestionMark, LucideHistory, LucideLayoutDashboard, LucideListTodo, LucideMenu, LucideMoon, LucidePresentation, LucideSearch, LucideSun, LucideX],
  host: { '(document:keydown)': 'onKey($event)' },
  template: `
    @if (publicPage()) {
      <router-outlet />
    } @else {
    <a class="skip-link" href="#main" (click)="skip($event)">Skip to main content</a>

    <aside id="sidebar" class="sidebar" [class.open]="navOpen()" aria-label="Navigation">
      <div class="profile">
        <span class="avatar avatar-lg" aria-hidden="true">{{ initials() }}</span>
        <div class="profile-text">
          @if (store.me(); as me) {
            <p class="profile-name" data-testid="user-name">{{ me.displayName }}</p>
            <p class="profile-role"><span class="role-badge" data-testid="role-badge">{{ me.roleLabel }}</span></p>
            <p class="profile-note"><span class="auth-badge" [class.fallback]="me.authMode !== 'Keycloak'"
               data-testid="auth-mode">Auth: {{ me.authMode }}</span></p>
            <form #logoutForm method="post" action="/logout" class="logout-form" (submit)="logout($event, logoutForm)">
              <input type="hidden" name="_csrf">
              <button type="submit" class="btn btn-sm logout-btn" data-testid="logout" [disabled]="loggingOut()">Log out</button>
            </form>
          }
        </div>
        <button type="button" class="icon-btn side-close" (click)="navOpen.set(false)" aria-label="Close navigation">
          <svg lucideX [size]="18"></svg>
        </button>
      </div>
      <nav class="side-nav" aria-label="Main">
        <a routerLink="/my-dashboard" routerLinkActive="active" ariaCurrentWhenActive="page" (click)="navOpen.set(false)" data-testid="my-dashboard">
          <svg lucideLayoutDashboard [size]="20"></svg><span>{{ homeLabel() }}</span>
          @if (decide.enabled() && decide.list().length) { <span class="nav-count" [attr.aria-label]="decide.list().length + ' to decide'">{{ decide.list().length }}</span> }
          <span class="nav-dot" aria-hidden="true"></span></a>
        @if (store.me()?.roles?.includes('PMO_COORDINATOR')) {
        <a routerLink="/dashboard/coordinator/meeting" routerLinkActive="active" ariaCurrentWhenActive="page" (click)="navOpen.set(false)" data-testid="meeting-view">
          <svg lucidePresentation [size]="20"></svg><span>Meeting view</span><span class="nav-dot" aria-hidden="true"></span></a>
        }
        <a routerLink="/" routerLinkActive="active" ariaCurrentWhenActive="page" (click)="navOpen.set(false)" [routerLinkActiveOptions]="exact">
          <svg lucideLayoutDashboard [size]="20"></svg><span>Cases</span><span class="nav-dot" aria-hidden="true"></span></a>
        @if (store.can('actions:read')) {
        <a routerLink="/actions" routerLinkActive="active" ariaCurrentWhenActive="page" (click)="navOpen.set(false)">
          <svg lucideListTodo [size]="20"></svg><span>Next actions</span><span class="nav-dot" aria-hidden="true"></span></a>
        }
        @if (store.can('audit:read')) {
        <a routerLink="/audit" routerLinkActive="active" ariaCurrentWhenActive="page" (click)="navOpen.set(false)">
          <svg lucideHistory [size]="20"></svg><span>Audit log</span><span class="nav-dot" aria-hidden="true"></span></a>
        }
      </nav>
      <div class="sidebar-foot">
        <a class="brand" routerLink="/" (click)="navOpen.set(false)">
          <svg class="brand-mark" viewBox="0 0 24 24" aria-hidden="true">
            <rect x="2" y="15" width="5" height="6" rx="1" fill="currentColor" opacity=".45" />
            <rect x="9.5" y="9" width="5" height="12" rx="1" fill="currentColor" opacity=".7" />
            <rect x="17" y="3" width="5" height="18" rx="1" fill="currentColor" />
          </svg>
          Readiness Copilot
        </a>
        @if (store.meta(); as m) {
          <span class="mode-badge" [class.live]="m.aiOnline" [title]="m.aiReason" data-testid="ai-mode">
            <span class="mode-dot" aria-hidden="true"></span>
            <span class="sr-only">AI mode:</span>
            {{ m.aiOnline ? 'Live · ' + m.aiModel : 'Offline · fixtures' }}
          </span>
        }
      </div>
    </aside>
    @if (navOpen()) { <div class="scrim" (click)="navOpen.set(false)" aria-hidden="true"></div> }

    <div class="shell">
      <header class="topbar">
        <button type="button" class="icon-btn menu-btn" (click)="openNav()" aria-label="Open navigation"
                aria-controls="sidebar" [attr.aria-expanded]="navOpen()">
          <svg lucideMenu [size]="20"></svg>
        </button>
        <form class="top-search" role="search" (submit)="$event.preventDefault()">
          <label for="case-search" class="sr-only">Search employees or case IDs</label>
          <span class="search-field">
            <span class="top-search-icon" aria-hidden="true"><svg lucideSearch [size]="18"></svg></span>
            <input #search id="case-search" type="search" name="q" autocomplete="off" spellcheck="false"
                   placeholder="Search employees or case IDs…" aria-keyshortcuts="/" [value]="query()" (input)="setQuery($any($event.target).value)">
            <kbd class="search-key" aria-hidden="true">/</kbd>
          </span>
        </form>
        @if (store.meta(); as m) {
          <p class="top-date"><span class="top-date-label">Today</span>
            <time [attr.datetime]="m.referenceDate">{{ m.referenceDate | date: 'd MMM y' }}</time></p>
        }
        <div class="top-tools">
          @if (store.me()) { <app-live-badge /> }
          <button type="button" class="icon-btn" popovertarget="attention" data-tip="Needs you"
                  [attr.aria-label]="'Needs you: ' + decide.list().length + ' cases to decide, ' + inbox.list().length + ' inputs to acknowledge'">
            <svg lucideBell [size]="20"></svg>
            @if (bellCount(); as n) { <span class="count-badge" aria-hidden="true">{{ n }}</span> }
          </button>
          <button type="button" class="icon-btn" (click)="openShortcuts()" aria-haspopup="dialog" aria-label="Keyboard shortcuts"
                  aria-keyshortcuts="?" data-tip="Shortcuts (?)">
            <svg lucideCircleQuestionMark [size]="20"></svg>
          </button>
          <button type="button" class="icon-btn" (click)="toggleTheme()" [attr.aria-pressed]="dark()" aria-label="Dark theme"
                  [attr.data-tip]="dark() ? 'Light theme' : 'Dark theme'">
            @if (dark()) {<svg lucideSun [size]="20"></svg>} @else {<svg lucideMoon [size]="20"></svg>}
          </button>
        </div>
        <div id="attention" class="popover" popover aria-label="Needs you: inputs to acknowledge and cases to decide">
          @if (inbox.enabled()) {
            <p class="popover-title">Inputs to acknowledge</p>
            @for (i of inbox.list().slice(0, 4); track i.id) {
              <a class="popover-item" routerLink="/dashboard/coordinator" fragment="inbox" (click)="closeAttention()">
                <span class="avatar avatar-sm" aria-hidden="true">{{ i.authorName.slice(0, 1) }}</span>
                <span><strong>{{ i.authorName }}</strong><span class="meta block">{{ store.role(i.role) }} on {{ i.caseId }}</span></span>
              </a>
            } @empty {
              <p class="meta popover-empty">No open inputs.</p>
            }
            @if (inbox.list().length > 4) {
              <a class="popover-item" routerLink="/dashboard/coordinator" fragment="inbox" (click)="closeAttention()">See all {{ inbox.list().length }} in the inbox</a>
            }
          }
          @if (decide.enabled()) {
          <p class="popover-title">Needs your decision</p>
          @for (d of decide.list(); track d.c.caseId) {
            <a class="popover-item" [routerLink]="['/cases', d.c.caseId]" fragment="decision" (click)="closeAttention()">
              <span class="avatar avatar-sm" aria-hidden="true">{{ initialsOf(d.c.employee) }}</span>
              <span><strong>{{ d.c.employee }}</strong><span class="meta block">{{ d.why }}</span></span>
            </a>
          } @empty {
            <p class="meta">Nothing to decide. AI and tracker agree everywhere.</p>
          }
          } @else if (!inbox.enabled()) {
            <p class="meta popover-empty">Nothing needs you right now.</p>
          }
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
    </div>

    }

    <dialog #shortcuts class="dialog" aria-labelledby="shortcuts-h">
      <form method="dialog">
        <h2 id="shortcuts-h">Keyboard shortcuts</h2>
        <dl class="shortcuts">
          <dt><kbd class="key">/</kbd></dt><dd>Search employees or case IDs</dd>
          <dt><kbd class="key">?</kbd></dt><dd>Show this list</dd>
          <dt><kbd class="key">Esc</kbd></dt><dd>Close the evidence panel, a dialog or the menu; focus returns where you were</dd>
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
          <button type="button" class="toast-close" (click)="toasts.dismiss(t.id)" aria-label="Dismiss message">
            <svg lucideX [size]="16"></svg>
          </button>
        </p>
      }
    </div>
  `,
})
export class App {
  protected readonly store = inject(MetaStore);
  protected readonly toasts = inject(ToastStore);
  private readonly api = inject(Api);

  /** #93: public pages (the landing page) render without the app shell and need no login. */
  protected readonly publicPage = signal(window.location.pathname.startsWith('/welcome'));
  /** The coordinator's inbox of stakeholder inputs (#65); empty and never loaded for other roles. */
  protected readonly inbox = inject(InboxStore);
  /** The sidebar names the role's own start page (#63). */
  protected readonly homeLabel = computed(() => {
    const role = this.store.me()?.role;
    return role === 'PMO_COORDINATOR' ? 'Today' : role === 'TECH_LEAD' ? 'Technical validation' : role === 'MANAGEMENT' ? 'Readiness overview' : 'My dashboard';
  });
  /** #100 Part 3: only the cases where a decision matters, not every undecided case. */
  protected readonly decide = inject(DecideStore);
  protected readonly initialsOf = initials;
  protected readonly bellCount = computed(() => this.decide.list().length + this.inbox.list().length);

  /** Initials of the logged-in person for the avatar. */
  protected readonly initials = computed(() =>
    (this.store.me()?.displayName ?? '')
      .split(' ')
      .filter((w) => w)
      .map((w) => w[0])
      .join('')
      .slice(0, 2)
      .toUpperCase(),
  );

  protected readonly loggingOut = signal(false);

  /**
   * Logout is a form POST (Spring Security + CSRF), so the browser can follow the redirect through Keycloak's logout.
   * A form can only send `_csrf` as a parameter, which must be the masked token from /api/csrf, not the raw cookie (#95).
   */
  protected logout(event: Event, form: HTMLFormElement): void {
    event.preventDefault();
    if (this.loggingOut()) return;
    this.loggingOut.set(true);
    this.api.csrf().subscribe({
      next: ({ parameterName, token }) => {
        const input = form.querySelector<HTMLInputElement>('input[type=hidden]')!;
        input.name = parameterName;
        input.value = token;
        form.submit();
      },
      // no session any more (401 is handled globally) or server down: say so instead of failing silently
      error: (e: { status?: number }) => {
        this.loggingOut.set(false);
        if (e.status !== 401) this.toasts.show("Can't log out: the server did not answer. Is the backend running?", 'error');
      },
    });
  }
  private readonly router = inject(Router);
  private readonly shortcuts = viewChild.required<ElementRef<HTMLDialogElement>>('shortcuts');
  private readonly search = viewChild.required<ElementRef<HTMLInputElement>>('search');

  protected readonly exact = { paths: 'exact', queryParams: 'ignored', fragment: 'ignored', matrixParams: 'ignored' } as const;

  /** Opt-in dark theme; index.html applies the saved choice before first paint. */
  protected readonly dark = signal(document.documentElement.dataset['theme'] === 'dark');
  /** The mobile navigation drawer (below 900px). */
  protected readonly navOpen = signal(false);
  /** The case search text, mirrored from the dashboard's ?q= so a reload or link keeps it. */
  protected readonly query = signal('');

  constructor() {
    // A new page (not a filter or #fragment change): move focus to <main> so keyboard and screen-reader users start
    // at the content instead of on <body> where the clicked link used to be. Typing in search keeps its focus.
    let lastPath: string | null = null;
    this.router.events.pipe(filter((e): e is NavigationEnd => e instanceof NavigationEnd), takeUntilDestroyed()).subscribe((e) => {
      const tree = this.router.parseUrl(e.urlAfterRedirects);
      const path = e.urlAfterRedirects.split(/[?#]/)[0];
      this.query.set(path === '/' ? (tree.queryParams['q'] ?? '') : this.query());
      if (lastPath !== null && path !== lastPath && document.activeElement !== this.search().nativeElement) {
        document.getElementById('main')?.focus({ preventScroll: true });
      }
      lastPath = path;
    });
  }

  /** Search always lists matching cases on the dashboard (the filter lives in ?q=). */
  protected setQuery(value: string): void {
    this.query.set(value);
    const onDashboard = this.router.url.split(/[?#]/)[0] === '/';
    this.router.navigate(['/'], { queryParams: { q: value || null }, queryParamsHandling: onDashboard ? 'merge' : '', replaceUrl: onDashboard });
  }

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

  protected openNav(): void {
    this.navOpen.set(true);
    setTimeout(() => document.querySelector<HTMLElement>('.side-nav a')?.focus());
  }

  protected closeAttention(): void {
    document.getElementById('attention')?.hidePopover();
  }

  /** "/" focuses search and "?" opens the shortcut list (unless typing); Esc closes the mobile menu. */
  protected onKey(e: KeyboardEvent): void {
    const typing = !!(e.target as HTMLElement).closest('input, textarea, select, [contenteditable]');
    if (e.key === 'Escape' && this.navOpen()) {
      this.navOpen.set(false);
      document.querySelector<HTMLElement>('.menu-btn')?.focus();
    } else if (e.key === '/' && !typing && !e.ctrlKey && !e.metaKey) {
      e.preventDefault();
      this.search().nativeElement.focus();
    } else if (e.key === '?' && !typing && !e.ctrlKey && !e.metaKey) {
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
