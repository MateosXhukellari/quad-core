import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  LucideChevronDown, LucideChevronUp, LucideChevronsUpDown, LucideClock, LucideEye, LucideFileQuestionMark, LucideGavel,
  LucideLock, LucideRefreshCw, LucideTriangleExclamationPoint,
} from '@lucide/angular';
import { RouterLink } from '@angular/router';
import { Api, CaseSummary, LEVEL_WORD } from '../api';
import { CaseStore, DecideStore, MetaStore, ToastStore, initials } from '../meta.store';
import { BANDS, ReadinessStepper, band, capOf } from './readiness-stepper';
import { LiveEvent, LiveEvents, changedCases } from '../role-dashboards/live';
import { describeInput } from '../role-dashboards/coordinator/inbox-store';

type Flag = 'high' | 'blocked' | 'stale' | 'missing' | 'undecided' | 'conflict' | 'mismatch';
type SortKey = 'caseId' | 'employee' | 'project' | 'manager' | 'tracker' | 'lastUpdate' | 'risk' | 'readiness';

/** `decide` = the cases where a decision matters (#100 Part 3, DecideStore). */
const FLAGS: Record<Flag, (c: CaseSummary, decide: Set<string>) => boolean> = {
  high: (c) => c.risk === 'HIGH',
  blocked: (c) => c.blocked,
  stale: (c) => c.stale,
  missing: (c) => c.missingInfo,
  undecided: (c, decide) => decide.has(c.caseId),
  conflict: (c) => c.conflicts > 0,
  mismatch: (c) => c.mismatch,
};

/** The KPI cards: the five questions a coordinator triages by. Each one is also a filter. */
const KPIS: { flag: Flag; label: string }[] = [
  { flag: 'high', label: 'High risk' },
  { flag: 'blocked', label: 'Blocked or access not usable' },
  { flag: 'stale', label: 'Stale tracker row' },
  { flag: 'missing', label: 'Missing information' },
  { flag: 'undecided', label: 'Needs your decision' },
];

const CHIPS: { flag: Flag; label: string }[] = [
  { flag: 'conflict', label: 'Conflicting updates' },
  { flag: 'mismatch', label: 'Tracker differs from evidence' },
];

const RISK_RANK = { HIGH: 0, MEDIUM: 1, LOW: 2 };

/**
 * The coordinator's first screen: five counts that double as filters, then every case in a sortable table with its
 * readiness workflow. Search (top bar) and filters live in the query string, so a view can be linked and reloaded.
 */
@Component({
  selector: 'app-dashboard',
  imports: [
    RouterLink, DatePipe, ReadinessStepper, LucideChevronDown, LucideChevronUp, LucideChevronsUpDown, LucideClock, LucideEye,
    LucideFileQuestionMark, LucideGavel, LucideLock, LucideRefreshCw, LucideTriangleExclamationPoint,
  ],
  templateUrl: './dashboard.html',
})
export class Dashboard {
  private readonly api = inject(Api);
  private readonly toasts = inject(ToastStore);
  protected readonly store = inject(MetaStore);
  private readonly caseStore = inject(CaseStore);
  private readonly decideStore = inject(DecideStore);
  private readonly decideIds = computed(() => new Set(this.decideStore.list().map((d) => d.c.caseId)));
  protected readonly cases = this.caseStore.cases;
  private readonly live = inject(LiveEvents);
  /** Rows that just changed live get a short highlight (#65). */
  protected readonly changed = changedCases(this.live);
  /** The latest stakeholder input per case, to say in the toast what changed it. */
  private readonly lastInput = new Map<string, LiveEvent<'input.created'>['data']>();

  constructor() {
    // Live table (#65): rows update in place when any window changes a case; reconnects re-fetch (no replay).
    this.live.on('input.created').pipe(takeUntilDestroyed()).subscribe(({ data }) => this.lastInput.set(data.caseId, data));
    this.live
      .on('case.updated', 'decision.recorded', 'open')
      .pipe(takeUntilDestroyed())
      .subscribe((e) => this.refresh(e.type === 'case.updated' ? (e.data as LiveEvent<'case.updated'>['data']) : null));
  }

  /** Bound from the query string (withComponentInputBinding), or by a role dashboard that embeds this table. */
  readonly q = input<string>();
  readonly flag = input<string>();
  /** Readiness band index (0 = Missing data … 4 = Final), from Today's pipeline bar (#100). */
  readonly band = input<string>();

  protected readonly kpis = KPIS;
  protected readonly chips = CHIPS;
  protected readonly word = LEVEL_WORD;
  protected readonly skeletonRows = [1, 2, 3, 4, 5, 6];
  protected readonly columns: { key: SortKey; label: string; fold?: boolean }[] = [
    { key: 'caseId', label: 'Case ID' },
    { key: 'employee', label: 'Employee' },
    { key: 'project', label: 'Project', fold: true },
    { key: 'manager', label: 'Line manager', fold: true },
    { key: 'tracker', label: 'Tracker status' },
    { key: 'lastUpdate', label: 'Last update', fold: true },
    { key: 'risk', label: 'Risk' },
    { key: 'readiness', label: 'Readiness workflow' },
  ];

  /** Sorted by risk first by default (the server's order); clicking a header sorts by it, again to reverse. */
  protected readonly sort = signal<{ key: SortKey; dir: 1 | -1 }>({ key: 'risk', dir: 1 });
  /** Case id being re-analysed, to disable its button. */
  protected readonly analysing = signal<string | null>(null);

  private readonly all = computed(() => (this.cases.hasValue() ? this.cases.value() : []));
  protected readonly total = computed(() => this.all().length);
  protected readonly active = computed(() => (this.flag() && this.flag()! in FLAGS ? (this.flag() as Flag) : null));

  protected readonly counts = computed(() => {
    const all = this.all();
    return Object.fromEntries(Object.entries(FLAGS).map(([f, test]) => [f, all.filter((c) => test(c, this.decideIds())).length])) as Record<Flag, number>;
  });

  protected readonly rows = computed(() => {
    const q = (this.q() ?? '').trim().toLowerCase();
    const flag = this.active();
    const b = this.band() ? +this.band()! : null;
    const { key, dir } = this.sort();
    const levels = this.store.levels().map((l) => l.code);
    const value = (c: CaseSummary): string | number => {
      switch (key) {
        case 'risk': return RISK_RANK[c.risk];
        case 'readiness': return c.suggestedLevel === 'CANNOT_ASSESS' ? -1 : levels.indexOf(c.suggestedLevel);
        case 'tracker': return c.trackerStatus.toLowerCase();
        default: return (c[key] ?? '').toString().toLowerCase();
      }
    };
    return this.all()
      .map((c, i) => ({ c, i }))
      .filter(({ c }) => (!flag || FLAGS[flag](c, this.decideIds())) && (b === null || band(c.suggestedLevel) === b) && (!q || matches(c, q)))
      .sort((a, b) => {
        const x = value(a.c), y = value(b.c);
        return (x < y ? -1 : x > y ? 1 : 0) * dir || a.i - b.i; // ties keep the server's risk order
      })
      .map(({ c }) => ({ c, initials: initials(c.employee), cap: capOf(c) }));
  });

  protected readonly activeLabel = computed(() => {
    const f = this.active();
    const b = this.band();
    if (b && BANDS[+b]) return +b === 0 ? 'Missing data' : BANDS[+b].name;
    return [...KPIS, ...CHIPS].find((k) => k.flag === f)?.label ?? null;
  });

  /** aria-sort per column. */
  protected readonly sorted = computed(() => {
    const s = this.sort();
    return Object.fromEntries(this.columns.map((c) => [c.key, c.key !== s.key ? 'none' : s.dir === 1 ? 'ascending' : 'descending']));
  });

  protected sortBy(key: SortKey): void {
    this.sort.update((s) => ({ key, dir: s.key === key ? (-s.dir as 1 | -1) : 1 }));
  }


  /** Re-fetches the list and, for a change made by a stakeholder input, says what changed in a toast. */
  private refresh(updated: { caseId: string; reason: string } | null): void {
    const before = this.all().find((c) => c.caseId === updated?.caseId);
    this.api.cases().subscribe({
      next: (list) => {
        this.cases.set(list);
        const after = list.find((c) => c.caseId === updated?.caseId);
        const input = updated && this.lastInput.get(updated.caseId);
        if (after && input && updated.reason === 'input') {
          this.lastInput.delete(updated.caseId);
          this.toasts.show(changeText(before, after, `${this.store.role(input.role)} ${input.authorName} ${describeInput(input, (l) => this.store.level(l))}`));
        }
      },
      error: () => this.cases.reload(),
    });
  }

  /** Re-runs the pipeline for one case (audited as REANALYZED) and refreshes the list. */
  protected reanalyse(c: CaseSummary): void {
    this.analysing.set(c.caseId);
    this.api.analyze(c.caseId).subscribe({
      next: (a) => {
        this.analysing.set(null);
        const now = this.store.level(a.readiness.suggestedLevel);
        this.toasts.show(
          a.readiness.suggestedLevel === c.suggestedLevel
            ? `Re-analysed ${c.employee}: the suggestion is still ${now}.`
            : `Re-analysed ${c.employee}: the suggestion changed to ${now}.`,
        );
        this.cases.reload();
      },
      error: (e: HttpErrorResponse) => {
        this.analysing.set(null);
        this.toasts.show(
          e.status === 0 || e.status >= 500
            ? `Can't re-analyse ${c.employee}: the server on :8080 did not answer. Is the backend running?`
            : `Can't re-analyse ${c.employee} (error ${e.status}).`,
          'error',
        );
      },
    });
  }
}

/** shortcut: the toast compares the row before and after from /api/cases; a richer diff needs the case.updated payload to carry it. */
function changeText(before: CaseSummary | undefined, after: CaseSummary, who: string | null): string {
  const parts = [`${after.employee}: ${who ?? 'the case was re-analysed'}.`];
  if (before && before.suggestedLevel !== after.suggestedLevel) parts.push(`AI now suggests ${after.suggestedLevelLabel}.`);
  if (before && before.conflicts > after.conflicts) parts.push(before.conflicts - after.conflicts > 1 ? 'Conflicts resolved.' : 'Conflict resolved.');
  if (before && before.risk !== after.risk) parts.push(`Risk is now ${LEVEL_WORD[after.risk].toLowerCase()}.`);
  return parts.join(' ');
}

function matches(c: CaseSummary, q: string): boolean {
  return [c.caseId, c.employee, c.project, c.manager, c.trackerStatus, c.suggestedLevelLabel].some((v) => v?.toLowerCase().includes(q));
}
