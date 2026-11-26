import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { LucideCheck, LucideClock, LucideFileQuestionMark, LucideTriangleExclamationPoint } from '@lucide/angular';
import { tap } from 'rxjs';
import { Api, CaseSummary, LEVEL_WORD, Severity } from '../../api';
import { CaseStore, MetaStore } from '../../meta.store';
import { RiskMatrix } from '../risk-matrix';
import { BANDS, ReadinessStepper, band } from '../../dashboard/readiness-stepper';
import { LiveEvents, changedCases } from '../live';

/** Shades of the one accent for the ordinal readiness bands (never a rainbow); band 0 is neutral. */
const BAND_FILL = ['var(--neutral-bg)', 'color-mix(in srgb, var(--accent) 25%, var(--surface))', 'color-mix(in srgb, var(--accent) 50%, var(--surface))', 'color-mix(in srgb, var(--accent) 75%, var(--surface))', 'var(--accent)'];
const RISKS: Severity[] = ['HIGH', 'MEDIUM', 'LOW'];
const LOW_WORD: Record<Severity, string> = { HIGH: 'high', MEDIUM: 'medium', LOW: 'low' };

/**
 * Management (#68): readiness, risks, delays and where to intervene, read-only. Numbers come from /api/overview (#62);
 * every number is a link that sets ?show= and lists the cases behind it, so a view can be shared.
 */
@Component({
  selector: 'app-management',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DatePipe, ReadinessStepper, RiskMatrix, LucideCheck, LucideClock, LucideFileQuestionMark, LucideTriangleExclamationPoint],
  templateUrl: './management.html',
  styleUrl: './management.css',
})
export class Management {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  private readonly caseStore = inject(CaseStore);
  private readonly live = inject(LiveEvents);

  /** ?show= (withComponentInputBinding): which cases the drill-down lists. */
  readonly show = input<string>();

  protected readonly loadedAt = signal<number | null>(null);
  protected readonly overview = rxResource({ stream: () => this.api.overview().pipe(tap(() => this.loadedAt.set(Date.now()))) });
  protected readonly actions = rxResource({ stream: () => this.api.actions() });
  protected readonly changed = changedCases(this.live);
  protected readonly word = LEVEL_WORD;
  protected readonly risks = RISKS;
  protected readonly low = LOW_WORD;

  protected readonly ov = computed(() => (this.overview.hasValue() ? this.overview.value() : null));
  protected readonly cases = this.caseStore.list;

  protected readonly bands = computed(() => {
    const ov = this.ov();
    if (!ov) return [];
    let x = 0;
    return BANDS.map((b, i) => {
      const n = b.levels.reduce((sum, l) => sum + (ov.byLevel[l] ?? 0), 0);
      const w = ov.totalCases ? (n / ov.totalCases) * 100 : 0;
      const seg = { i, name: b.name, n, x, w, fill: BAND_FILL[i] };
      x += w;
      return seg;
    });
  });

  protected readonly ready = computed(() => {
    const ov = this.ov();
    const n = this.bands().filter((b) => b.i >= 3).reduce((s, b) => s + b.n, 0);
    return { n, pct: ov?.totalCases ? Math.round((n / ov.totalCases) * 100) : 0 };
  });

  protected readonly projects = computed(() => {
    const p = this.ov()?.byProject ?? [];
    const max = Math.max(1, ...p.map((r) => r.cases));
    return p.map((r) => ({ ...r, key: r.project ?? '', w: (r.cases / max) * 100, hw: (r.highRisk / max) * 100 }));
  });

  protected readonly movements = computed(() => {
    const m = Object.entries(this.ov()?.byMovement ?? {});
    const max = Math.max(1, ...m.map(([, n]) => n));
    return m.map(([name, n]) => ({ name, n, w: (n / max) * 100 }));
  });

  /** Finding types across cases, from the open actions' linked findings ("ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL"). */
  protected readonly areas = computed(() => {
    const byType = new Map<string, Set<string>>();
    for (const g of this.actions.hasValue() ? this.actions.value() : []) {
      for (const { action } of g.actions) {
        for (const id of action.linkedFindingIds) {
          const type = id.slice(action.caseId.length + 1).split('-')[0];
          byType.set(type, (byType.get(type) ?? new Set()).add(action.caseId));
        }
      }
    }
    const max = Math.max(1, ...[...byType.values()].map((s) => s.size));
    return [...byType.entries()]
      .map(([type, ids]) => ({ type, label: type === 'CONFLICT' ? 'Conflicting updates' : this.store.findingType(type), ids, n: ids.size, w: (ids.size / max) * 100 }))
      .sort((a, b) => b.n - a.n || a.label.localeCompare(b.label));
  });

  protected readonly topAreas = computed(() => this.areas().slice(0, 2));

  /** Stale rows, longest without an update first. */
  protected readonly delays = computed(() => {
    const stale = new Set(this.ov()?.stale ?? []);
    return this.cases()
      .filter((c) => stale.has(c.caseId))
      .map((c) => ({ c, days: -(this.store.daysFromAsOf(c.lastUpdate) ?? 0) }))
      .sort((a, b) => b.days - a.days);
  });
  protected readonly noDate = computed(() => {
    const ids = new Set(this.ov()?.missingReadinessDate ?? []);
    return this.cases().filter((c) => ids.has(c.caseId));
  });

  /** The drill-down: which cases a clicked number stands for. */
  protected readonly drill = computed<{ label: string; rows: CaseSummary[] } | null>(() => {
    const [kind, ...rest] = (this.show() ?? '').split(':');
    const arg = rest.join(':');
    const ov = this.ov();
    if (!kind || !ov) return null;
    const ids = (list: string[]) => (c: CaseSummary) => list.includes(c.caseId);
    const pick: Record<string, [string, (c: CaseSummary) => boolean]> = {
      ready: ['Ready with support or better', (c) => band(c.suggestedLevel) >= 3],
      high: ['High risk', (c) => c.risk === 'HIGH'],
      stale: ['Stale tracker rows', ids(ov.stale)],
      nodate: ['No readiness date', ids(ov.missingReadinessDate)],
      blocked: ['Blocked', ids(ov.blocked)],
      band: [BANDS[+arg]?.name ?? '', (c) => band(c.suggestedLevel) === +arg],
      risk: [`${LEVEL_WORD[arg as Severity] ?? arg} risk`, (c) => c.risk === arg],
      project: [arg ? `Project ${arg}` : 'No project', (c) => (c.project ?? '') === arg],
      movement: [arg, (c) => c.movement === arg],
      area: [this.areas().find((a) => a.type === arg)?.label ?? arg, (c) => !!this.areas().find((a) => a.type === arg)?.ids.has(c.caseId)],
    };
    const p = pick[kind];
    return p ? { label: p[0], rows: this.cases().filter(p[1]) } : null;
  });

  constructor() {
    // Live counters: anything that changes a case re-fetches the aggregates (no replay after a reconnect, so refetch too).
    this.live
      .on('case.updated', 'decision.recorded', 'open')
      .pipe(takeUntilDestroyed())
      .subscribe((e) => {
        if (e.type === 'open' && !this.loadedAt()) return;
        this.overview.reload();
        this.actions.reload();
        this.caseStore.cases.reload();
      });
    // A clicked number reveals its list: bring it into view (keyboard and screen-reader users land on its heading).
    effect(() => {
      if (this.show()) setTimeout(() => document.getElementById('drill-h')?.focus());
    });
  }

  protected retry(): void {
    this.overview.reload();
    this.actions.reload();
  }
}
