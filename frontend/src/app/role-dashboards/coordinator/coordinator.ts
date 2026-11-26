import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, map, of } from 'rxjs';
import { Api, CaseAnalysis, CaseSummary, RoleInput } from '../../api';
import { CaseStore, DecideStore, MetaStore, ToastStore, headline, initials, isNewInfo } from '../../meta.store';
import { LiveEvents } from '../../session';
import { CAP_SHORT, capOf } from '../../dashboard/readiness-stepper';
import { TodayGlance } from './glance';
import { changedCases } from '../live';
import { InboxStore, describeInput } from './inbox-store';

/**
 * "Today" (#100 Part 1), the PMO coordinator's start page: one sentence on what to do, readiness at a glance, then
 * three short queues, each row with one button: Decide (only where it matters, Part 3), Changed since you looked
 * (the live inbox, #65) and Chase (who holds the open actions). Everything else is one click deeper.
 * shortcut: computed client-side from /api/cases, /api/audit, /api/inputs and /api/actions; switch to /api/today
 * (#99, with lastSeenAt) and Nudge (#97) when they land.
 */
@Component({
  selector: 'app-coordinator',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DatePipe, TodayGlance],
  templateUrl: './today.html',
  styleUrl: './today.css',
})
export class Coordinator {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  private readonly toasts = inject(ToastStore);
  protected readonly decide = inject(DecideStore);
  protected readonly inbox = inject(InboxStore);
  protected readonly caseStore = inject(CaseStore);
  protected readonly cases = this.caseStore.cases;
  protected readonly actions = rxResource({ stream: () => this.api.actions() });
  /** Owner role the Chase list is filtered to (query string, set by the Waiting-on bars). */
  readonly owner = input<string>();

  protected readonly changedIds = changedCases(inject(LiveEvents));
  /** The previous look, captured before this visit records a new one (on leaving the page). */
  protected readonly prevSeen = this.inbox.lastSeen();
  protected readonly busy = signal<string | null>(null);
  /** Rows sliding out after Accept (inbox-zero feel); the reload then removes them. */
  protected readonly leaving = signal(new Set<string>());
  protected readonly greeting = new Date().getHours() < 12 ? 'Good morning' : new Date().getHours() < 18 ? 'Good afternoon' : 'Good evening';

  constructor() {
    inject(LiveEvents)
      .on('case.updated', 'decision.recorded', 'open')
      .pipe(takeUntilDestroyed())
      .subscribe(() => {
        this.decide.reload();
        this.actions.reload();
      });
    inject(DestroyRef).onDestroy(() => this.inbox.markSeen());
  }

  private readonly byId = computed(() => new Map(this.caseStore.list().map((c) => [c.caseId, c])));

  /** Open actions per owner role, the coordinator's own excluded: who to chase. Overdue first. */
  protected readonly chase = computed(() => {
    const groups = this.actions.hasValue() ? this.actions.value() : [];
    return groups
      .filter((g) => g.ownerRole !== 'PMO_COORDINATOR' && g.actions.length)
      .map((g) => {
        const lines = g.actions.map(({ action: a }) => ({ a, due: this.store.dueText(a.dueDate) }));
        const names = [...new Set(lines.map((l) => l.a.employeeName))];
        return {
          role: g.ownerRole,
          label: g.ownerLabel,
          n: lines.length,
          overdue: lines.filter((l) => l.due.overdue).length,
          who: names.slice(0, 2).join(', ') + (names.length > 2 ? ` +${names.length - 2}` : ''),
          next: lines.sort((x, y) => x.a.dueDate.localeCompare(y.a.dueDate)).map((l) => ({ ...l, headline: headline(l.a.action) }))[0],
          text: `Hi ${g.ownerLabel}, a follow-up from the onboarding status meeting. Could you update me on these?\n`
            + lines.map((l) => `- ${l.a.employeeName} (${l.a.caseId}): ${l.a.action} (${l.due.text})`).join('\n'),
        };
      })
      .sort((x, y) => y.overdue - x.overdue || y.n - x.n);
  });
  protected readonly chaseShown = computed(() => (this.owner() ? this.chase().filter((g) => g.role === this.owner()) : this.chase()));

  /* ---------- Decide ---------- */
  /** The one evidence item behind each Decide row (opens in the case's evidence rail); cached analyses, fetched in parallel. */
  private readonly decideIds = computed(() => this.decide.list().map((d) => d.c.caseId).join(','));
  private readonly evidence = rxResource({
    params: () => this.decideIds() || undefined,
    stream: ({ params }) =>
      forkJoin(Object.fromEntries(params.split(',').map((id) => [id, this.api.case(id).pipe(map(keyEvidence), catchError(() => of(null)))]))),
  });

  protected readonly decideRows = computed(() =>
    this.decide.list().map((d) => {
      const cap = capOf(d.c);
      return {
        ...d,
        ev: this.evidence.value()?.[d.c.caseId] ?? null,
        initials: initials(d.c.employee),
        missing: d.c.suggestedLevel === 'CANNOT_ASSESS',
        tracker: d.c.trackerLevel ? this.store.level(d.c.trackerLevel) : d.c.trackerStatus,
        cap: cap ? CAP_SHORT[cap] : null,
      };
    }),
  );

  /* ---------- Changed since you looked ---------- */
  protected readonly changes = computed(() => {
    const open = this.inbox.list();
    const openEv = new Set(open.map((i) => i.evidenceId));
    const level = (l: string) => this.store.level(l);
    const seen = this.prevSeen ? Date.parse(this.prevSeen) : 0; // first visit: everything is new
    const inputs = open.map((i) => ({
      key: `in-${i.id}`, at: i.createdAt, caseId: i.caseId, input: i,
      text: `${this.store.role(i.role)} ${i.authorName} ${describeInput(i, level)}`,
    }));
    const events = (this.decide.audit.value() ?? [])
      .filter((e) => e.caseId && isNewInfo(e) && Date.parse(e.at) > seen && !openEv.has(e.details.split(' ')[0]))
      .map((e) => ({
        key: `ev-${e.id}`, at: e.at, caseId: e.caseId!, input: null,
        text: `${e.actor} ${describeInput({ type: e.eventType.replace(/^INPUT_/, '') }, level)}`,
      }));
    return [...inputs, ...events]
      .sort((x, y) => Date.parse(y.at) - Date.parse(x.at))
      .map((x) => ({ ...x, employee: this.byId().get(x.caseId)?.employee ?? x.caseId, isNew: Date.parse(x.at) > seen }));
  });
  protected readonly changesShown = computed(() => this.changes().slice(0, 5));
  protected readonly newCount = computed(() => this.changes().filter((x) => x.isNew).length);

  protected accept(c: CaseSummary): void {
    this.busy.set(c.caseId);
    this.api.decide(c.caseId, { type: 'ACCEPT', overrideLevel: null, reason: '', decidedBy: this.store.me()?.displayName ?? 'Coordinator' }).subscribe({
      next: () => {
        this.busy.set(null);
        this.leaving.update((s) => new Set(s).add(c.caseId));
        this.toasts.show(`Accepted ${c.suggestedLevelLabel} for ${c.employee}. It is now the official readiness.`);
        setTimeout(() => this.decide.reload(), 300); // let the row slide out first
        // forget it once the reload has removed the row, so a later reason to decide shows the case again
        setTimeout(() => this.leaving.update((s) => { const n = new Set(s); n.delete(c.caseId); return n; }), 3000);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(null);
        this.toasts.show(
          e.status === 0 || e.status >= 500
            ? `Can't record the decision for ${c.employee}: the server on :8080 did not answer. Is the backend running?`
            : `Can't record the decision for ${c.employee}: ${e.error?.detail ?? `error ${e.status}`}.`,
          'error',
        );
      },
    });
  }

  /** Inbox-zero feel: the row slides out while the server records the acknowledgement; it comes back if that fails. */
  protected acknowledge(key: string, i: RoleInput): void {
    this.leaving.update((s) => new Set(s).add(key));
    // after the 300ms slide-out, so the server's quick answer doesn't cut the animation short
    setTimeout(() => this.inbox.acknowledge(i, i.authorName, (ok) => {
      if (!ok) this.leaving.update((s) => { const n = new Set(s); n.delete(key); return n; });
    }), 300);
  }

  protected copy(text: string): void {
    void this.toasts.copy(text);
  }

  /** Summary links move keyboard focus to the section too, not only the scroll position. */
  protected focus(id: string): void {
    setTimeout(() => document.getElementById(id)?.focus({ preventScroll: true }));
  }
}

/** The evidence that best explains why the case needs a decision: the conflict's winning claim, else the top finding's. */
function keyEvidence(a: CaseAnalysis): string | null {
  const finding = [...a.findings].sort((x, y) => +(y.severity === 'HIGH') - +(x.severity === 'HIGH'))[0];
  return a.conflicts[0]?.winning.evidenceId ?? finding?.evidenceIds[0] ?? a.readiness.supportingEvidence[0]?.evidenceId ?? null;
}
