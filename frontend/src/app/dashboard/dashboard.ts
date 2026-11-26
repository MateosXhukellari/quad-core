import { DatePipe } from '@angular/common';
import { Component, ElementRef, computed, inject, input, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { Api, CaseSummary, LEVEL_WORD } from '../api';
import { MetaStore } from '../meta.store';

type Flag = 'high' | 'blocked' | 'stale' | 'missing' | 'undecided' | 'conflict' | 'mismatch';

const FLAGS: Record<Flag, (c: CaseSummary) => boolean> = {
  high: (c) => c.risk === 'HIGH',
  blocked: (c) => c.blocked,
  stale: (c) => c.stale,
  missing: (c) => c.missingInfo,
  undecided: (c) => !c.officialLevel,
  conflict: (c) => c.conflicts > 0,
  mismatch: (c) => c.mismatch,
};

/** The KPI strip: the five questions a coordinator triages by. Each one is also a filter. */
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

/** Why a row needs attention, in the coordinator's words (derived from the row's flags). */
function reasons(c: CaseSummary): { text: string; tone: 'bad' | 'warn' }[] {
  const out: { text: string; tone: 'bad' | 'warn' }[] = [];
  if (c.blocked) out.push({ text: 'Access not usable', tone: 'bad' });
  if (!c.project) out.push({ text: 'Project missing', tone: 'bad' });
  if (!c.manager) out.push({ text: 'Manager missing', tone: 'bad' });
  if (c.conflicts > 0) out.push({ text: c.conflicts === 1 ? 'Conflicting update' : `${c.conflicts} conflicting updates`, tone: 'warn' });
  if (c.stale) out.push({ text: 'Tracker row stale', tone: 'warn' });
  if (c.mismatch) out.push({ text: 'Tracker differs from evidence', tone: 'warn' });
  if (c.missingInfo && c.project && c.manager) out.push({ text: 'Information missing', tone: 'warn' });
  return out;
}

/**
 * The coordinator's first screen, a triage desk: five counts that double as filters, a search box ("/" focuses it) and
 * every case highest risk first (the server's order). Filters live in the query string, so a view can be linked.
 */
@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, DatePipe],
  templateUrl: './dashboard.html',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class Dashboard {
  private readonly router = inject(Router);
  protected readonly store = inject(MetaStore);
  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');

  /** Bound from the query string (withComponentInputBinding). */
  readonly q = input<string>();
  readonly flag = input<string>();

  protected readonly kpis = KPIS;
  protected readonly word = LEVEL_WORD;
  protected readonly chips = CHIPS;
  protected readonly skeletonRows = [1, 2, 3, 4, 5, 6];

  private readonly api = inject(Api);
  protected readonly cases = rxResource({ stream: () => this.api.cases() });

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
    return this.all()
      .filter((c) => (!flag || FLAGS[flag](c)) && (!q || matches(c, q)))
      .map((c) => ({ c, reasons: reasons(c), official: this.store.level(c.officialLevel) }));
  });

  protected readonly activeLabel = computed(() => {
    const f = this.active();
    return [...KPIS, ...CHIPS].find((k) => k.flag === f)?.label ?? null;
  });

  protected setQuery(value: string): void {
    this.router.navigate([], { queryParams: { q: value || null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** "/" jumps to search, like most triage tools; typing in a field is left alone. */
  protected onKey(e: KeyboardEvent): void {
    const t = e.target as HTMLElement;
    if (e.key === '/' && !e.metaKey && !e.ctrlKey && !t.closest('input, textarea, select, [contenteditable]')) {
      e.preventDefault();
      this.search()?.nativeElement.focus();
    }
  }
}

function matches(c: CaseSummary, q: string): boolean {
  return [c.caseId, c.employee, c.project, c.manager, c.trackerStatus, c.suggestedLevelLabel].some((v) => v?.toLowerCase().includes(q));
}
