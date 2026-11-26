import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import {
  LucideChevronDown, LucideChevronUp, LucideChevronsUpDown, LucideClock, LucideEye, LucideFileQuestionMark, LucideGavel,
  LucideLock, LucideRefreshCw, LucideTriangleExclamationPoint,
} from '@lucide/angular';
import { RouterLink } from '@angular/router';
import { Api, CaseSummary, LEVEL_WORD } from '../api';
import { CaseStore, MetaStore, ToastStore, initials } from '../meta.store';
import { ReadinessStepper } from './readiness-stepper';

type Flag = 'high' | 'blocked' | 'stale' | 'missing' | 'undecided' | 'conflict' | 'mismatch';
type SortKey = 'caseId' | 'employee' | 'project' | 'manager' | 'tracker' | 'lastUpdate' | 'risk' | 'readiness';

const FLAGS: Record<Flag, (c: CaseSummary) => boolean> = {
  high: (c) => c.risk === 'HIGH',
  blocked: (c) => c.blocked,
  stale: (c) => c.stale,
  missing: (c) => c.missingInfo,
  undecided: (c) => !c.officialLevel,
  conflict: (c) => c.conflicts > 0,
  mismatch: (c) => c.mismatch,
};

/** The KPI cards: the five questions a coordinator triages by. Each one is also a filter. */
const KPIS: { flag: Flag; label: string }[] = [
  { flag: 'high', label: 'High risk' },
  { flag: 'blocked', label: 'Blocked or access not usable' },
  { flag: 'stale', label: 'Stale tracker row' },
  { flag: 'missing', label: 'Missing information' },
  { flag: 'undecided', label: 'Awaiting your decision' },
];

const CHIPS: { flag: Flag; label: string }[] = [
  { flag: 'conflict', label: 'Conflicting updates' },
  { flag: 'mismatch', label: 'Tracker differs from evidence' },
];

const RISK_RANK = { HIGH: 0, MEDIUM: 1, LOW: 2 };

/**
 * Which readiness rule caps this row, from the row's flags (the full rule trail is on the case page).
 * R1 no project, R2 blocked without a reason, R5 access not usable.
 */
function capOf(c: CaseSummary): string | null {
  if (!c.project) return 'Capped: project or role missing, so readiness cannot be assessed (rule R1)';
  if (c.trackerStatus.toLowerCase() === 'blocked' && c.suggestedLevel === 'CANNOT_ASSESS') {
    return 'Capped: tracker says Blocked with no stated reason or KT evidence (rule R2)';
  }
  if (c.blocked) return 'Capped: access not usable, so at most Supported Execution until access is confirmed (rule R5)';
  return null;
}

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
  protected readonly cases = inject(CaseStore).cases;

  /** Bound from the query string (withComponentInputBinding). */
  readonly q = input<string>();
  readonly flag = input<string>();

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
    return Object.fromEntries(Object.entries(FLAGS).map(([f, test]) => [f, all.filter(test).length])) as Record<Flag, number>;
  });

  protected readonly rows = computed(() => {
    const q = (this.q() ?? '').trim().toLowerCase();
    const flag = this.active();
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
      .filter(({ c }) => (!flag || FLAGS[flag](c)) && (!q || matches(c, q)))
      .sort((a, b) => {
        const x = value(a.c), y = value(b.c);
        return (x < y ? -1 : x > y ? 1 : 0) * dir || a.i - b.i; // ties keep the server's risk order
      })
      .map(({ c }) => ({ c, initials: initials(c.employee), cap: capOf(c) }));
  });

  protected readonly activeLabel = computed(() => {
    const f = this.active();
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

function matches(c: CaseSummary, q: string): boolean {
  return [c.caseId, c.employee, c.project, c.manager, c.trackerStatus, c.suggestedLevelLabel].some((v) => v?.toLowerCase().includes(q));
}
