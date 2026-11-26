import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CaseStore, MetaStore } from '../../meta.store';
import { InboxStore, describeInput } from './inbox-store';

/** The inbox list: who said what on which case, with Acknowledge. Items new since the last look are marked. */
@Component({
  selector: 'app-inbox',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DatePipe],
  template: `
    @if (inbox.inputs.error()) {
      <div class="state state-error" role="alert">
        <h3>Can't load the inbox</h3>
        <p>Can't reach <code>/api/inputs</code> (role inputs, #60). Is the backend running with role inputs? Start it, then retry.</p>
        <button type="button" class="btn btn-sm" (click)="inbox.inputs.reload()">Retry</button>
      </div>
    } @else if (inbox.inputs.isLoading() && !inbox.inputs.hasValue()) {
      @for (k of [1, 2, 3]; track k) { <span class="skeleton skeleton-block inbox-skel" aria-hidden="true"></span> }
      <p class="sr-only" role="status">Loading the inbox…</p>
    } @else {
      <ul class="inbox" aria-live="polite">
        @for (r of rows(); track r.i.id) {
          <li [class.new]="r.isNew">
            <p class="who"><span class="tag tag-info">Human input · {{ store.role(r.i.role) }}</span>
              @if (r.isNew) { <span class="tag tag-accent">New</span> }</p>
            <p><strong>{{ r.i.authorName }}</strong> {{ r.text }} for
              <a [routerLink]="['/cases', r.i.caseId]">{{ r.employee }}</a>.</p>
            @if (r.i.note) { <p class="note">“{{ r.i.note }}”</p> }
            <p class="foot"><span class="meta"><span class="mono" translate="no">{{ r.i.evidenceId }}</span>,
              <time [attr.datetime]="r.i.createdAt">{{ r.i.createdAt | date: 'd MMM, HH:mm' }}</time></span>
              <button type="button" class="btn btn-secondary btn-sm" (click)="inbox.acknowledge(r.i, r.i.authorName)" [disabled]="inbox.acking() === r.i.id">
                {{ inbox.acking() === r.i.id ? 'Acknowledging…' : 'Acknowledge' }}</button></p>
          </li>
        } @empty {
          <li class="empty meta">Inbox clear. When a Technical Lead, Line Manager, HR or an employee adds an input, it appears here within a second.</li>
        }
      </ul>
    }
  `,
  styles: `
    .inbox { list-style: none; margin: 0; padding: 0; }
    .inbox li { padding: var(--s-3) 0; border-top: 1px solid var(--line); font-size: var(--t-sm); }
    .inbox li.new { box-shadow: inset 3px 0 0 var(--accent); padding-left: var(--s-3); }
    .inbox li.empty { border-top: 0; }
    .who { display: flex; flex-wrap: wrap; gap: var(--s-1); margin-bottom: var(--s-1); }
    .note { color: var(--ink-600); font-style: normal; }
    .foot { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--s-2); margin-top: var(--s-2); }
    .inbox-skel { height: 88px; }
  `,
})
export class Inbox {
  protected readonly inbox = inject(InboxStore);
  protected readonly store = inject(MetaStore);
  private readonly cases = inject(CaseStore);
  /** "New" is relative to the previous look, frozen when the inbox opens; then the look is recorded. */
  private readonly seenAtOpen = this.inbox.lastSeen();

  constructor() {
    this.inbox.markSeen();
  }

  protected readonly rows = computed(() => {
    const names = new Map(this.cases.list().map((c) => [c.caseId, c.employee]));
    return this.inbox.list().map((i) => ({
      i, employee: names.get(i.caseId) ?? i.caseId, isNew: i.createdAt > this.seenAtOpen,
      text: describeInput(i, (l) => this.store.level(l)),
    }));
  });
}
