import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CaseStore } from '../../meta.store';
import { Dashboard } from '../../dashboard/dashboard';
import { LiveBadge } from '../live-badge';
import { Inbox } from './inbox';
import { InboxStore } from './inbox-store';

/**
 * The PMO coordinator's desk (#65): what needs them now, the live case table (the main dashboard, updating in place)
 * and the inbox of stakeholder inputs to acknowledge. Everything follows #61 live events, no refresh needed.
 */
@Component({
  selector: 'app-coordinator',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, Dashboard, Inbox, LiveBadge],
  template: `
    <div class="page-head">
      <div>
        <h1>Coordinator desk</h1>
        <p>Every case and every stakeholder input, as it happens. Acknowledge what came in, then decide.</p>
      </div>
      <div class="head-side">
        <app-live-badge />
        <a class="btn btn-secondary" routerLink="/dashboard/coordinator/meeting">Open meeting view</a>
      </div>
    </div>

    <div class="top">
      <section class="now" aria-labelledby="now-h">
      <h2 id="now-h">Needs you now</h2>
      <ul>
        <li><a [routerLink]="[]" [queryParams]="{ flag: 'undecided' }" fragment="cases">
          <strong class="n">{{ awaiting().length }}</strong> awaiting your decision</a>
          <span class="meta">{{ awaitingHigh() }} of them high risk</span></li>
        <li><a href="#inbox" (click)="toInbox($event)"><strong class="n">{{ newInputs() }}</strong> new {{ newInputs() === 1 ? 'input' : 'inputs' }} since you last looked</a>
          <span class="meta">{{ inbox.list().length }} open in the inbox</span></li>
        <li><a [routerLink]="[]" [queryParams]="{ flag: 'high' }" fragment="cases"><strong class="n">{{ unowned().length }}</strong> high-risk {{ unowned().length === 1 ? 'case' : 'cases' }} with no next action</a>
          <span class="meta">@for (c of unowned(); track c.caseId; let last = $last) {{{ c.employee }}{{ last ? '' : ', ' }}} @empty {Every high-risk case has an owner.}</span></li>
      </ul>
    </section>

      <aside id="inbox" class="card desk-inbox" aria-labelledby="inbox-h" tabindex="-1">
        <h2 id="inbox-h">Inbox <span class="count">{{ inbox.list().length }}</span></h2>
        <app-inbox />
      </aside>
    </div>

    <div id="cases">
      <app-dashboard [q]="q()" [flag]="flag()"><h2 slot="head" class="table-h">Cases, live</h2></app-dashboard>
    </div>
  `,
  styles: `
    :host { display: block; }
    .head-side { display: flex; flex-wrap: wrap; align-items: center; gap: var(--s-3); }
    .top { display: grid; grid-template-columns: minmax(0, 1fr) minmax(300px, 440px); gap: var(--s-4); align-items: start; margin-bottom: var(--s-6); }
    .now h2 { font-size: var(--t-lg); margin-bottom: var(--s-2); }
    .now ul { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--s-3); }
    .now li { display: flex; flex-direction: column; gap: var(--s-1); padding: var(--s-4); background: var(--surface); border: 1px solid var(--line); border-left: 4px solid var(--accent); border-radius: var(--radius); }
    .now a { font-weight: 600; color: var(--ink-900); text-decoration: none; }
    .now a:hover { color: var(--accent-700); text-decoration: underline; }
    .n { font-family: var(--font-display); font-size: var(--t-2xl); margin-right: var(--s-1); font-variant-numeric: tabular-nums; }
    .desk-inbox { max-height: 420px; overflow: auto; overscroll-behavior: contain; }
    .desk-inbox:focus { outline: none; }
    .desk-inbox h2 { display: flex; align-items: center; gap: var(--s-2); margin-bottom: var(--s-2); }
    .count { font-size: var(--t-sm); font-family: var(--font-ui); padding: 0 var(--s-2); border-radius: 999px; background: var(--accent-50); color: var(--accent-700); }
    .table-h { margin-bottom: var(--s-3); }
    @media (max-width: 900px) { .top { grid-template-columns: minmax(0, 1fr); } .desk-inbox { max-height: none; } }
  `,
})
export class Coordinator {
  protected readonly inbox = inject(InboxStore);
  private readonly cases = inject(CaseStore);
  /** Bound from the query string; handed to the embedded case table. */
  readonly q = input<string>();
  readonly flag = input<string>();
  /** The previous look, captured before the inbox below records this one. */
  private readonly prevSeen = this.inbox.lastSeen();

  protected readonly awaiting = computed(() => this.cases.list().filter((c) => !c.officialLevel));
  protected readonly awaitingHigh = computed(() => this.awaiting().filter((c) => c.risk === 'HIGH').length);
  protected readonly newInputs = computed(() => this.inbox.list().filter((i) => i.createdAt > this.prevSeen).length);
  protected readonly unowned = computed(() => this.cases.list().filter((c) => c.risk === 'HIGH' && c.actions === 0));

  protected toInbox(e: Event): void {
    e.preventDefault();
    const el = document.getElementById('inbox');
    el?.scrollIntoView({ block: 'start' });
    el?.focus({ preventScroll: true });
  }
}
