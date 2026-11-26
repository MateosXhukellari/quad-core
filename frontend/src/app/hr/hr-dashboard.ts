import { DatePipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { rxResource, takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { LucideCircleAlert, LucideCircleCheck, LucideCircleDashed, LucideUsers } from '@lucide/angular';
import { forkJoin, of, switchMap } from 'rxjs';
import { Api, CaseAnalysis, ChecklistResult } from '../api';
import { MetaStore } from '../meta.store';
import { LiveEvents } from '../session';
import { LiveBadge, NeedItem, NeedsYouNow, RoleInputContext, RoleInputDialog } from '../ui';

/** Checklist items that say onboarding started correctly (checklist.json). */
const START_ITEMS = ['C01', 'C02', 'C03'] as const;
const SHORT: Record<string, string> = { C01: 'Start date and movement', C02: 'Project and role', C03: 'Manager / Technical Lead / KT owner' };

type Started = 'ok' | 'unconfirmed' | 'failing';
type Show = 'all' | Started;

interface Row {
  a: CaseAnalysis;
  started: Started;
  missing: ChecklistResult[];
  unconfirmed: ChecklistResult[];
  days: number | null;
  ctx: RoleInputContext;
  missingField: string;
}

/**
 * dashboard/hr (#70): start and movement information for every case, and whether onboarding started correctly
 * (checklist C01-C03). HR can confirm start details (START_CONFIRMED) or flag missing information (INFO_MISSING).
 */
@Component({
  selector: 'app-hr-dashboard',
  imports: [DatePipe, RouterLink, LiveBadge, NeedsYouNow, RoleInputDialog, LucideCircleAlert, LucideCircleCheck, LucideCircleDashed, LucideUsers],
  templateUrl: './hr-dashboard.html',
})
export class HrDashboard {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  protected readonly live = inject(LiveEvents);
  protected readonly short = SHORT;

  private readonly query = toSignal(inject(ActivatedRoute).queryParamMap, { requireSync: true });
  protected readonly show = computed<Show>(() => (['failing', 'unconfirmed', 'ok'].includes(this.query().get('show') ?? '') ? (this.query().get('show') as Show) : 'all'));
  protected readonly movement = computed(() => this.query().get('movement'));

  /** Every case in full: the checklist is only in the detail. */
  protected readonly cases = rxResource({
    stream: () => this.api.cases().pipe(switchMap((list) => (list.length ? forkJoin(list.map((c) => this.api.case(c.caseId))) : of([] as CaseAnalysis[])))),
  });

  protected readonly rows = computed<Row[]>(() => {
    if (!this.cases.hasValue()) return [];
    const movements = this.store.meta()?.movementTypes ?? {};
    const levels = this.store.levels();
    return this.cases.value().map((a) => {
      const items = a.checklist.filter((c) => (START_ITEMS as readonly string[]).includes(c.itemId));
      const missing = items.filter((c) => c.status === 'MISSING');
      const unconfirmed = items.filter((c) => c.status === 'UNKNOWN');
      const started: Started = missing.length ? 'failing' : unconfirmed.length ? 'unconfirmed' : 'ok';
      const days = this.store.daysFromAsOf(a.employee.startDate);
      const e = a.employee;
      return {
        a, started, missing, unconfirmed,
        days: days === null ? null : -days,
        ctx: { employeeName: e.name, startDate: e.startDate, movement: e.movement, movements, levels },
        missingField: !e.project ? 'project' : !e.manager ? 'manager' : '',
      };
    }).sort((x, y) => rank(x.started) - rank(y.started) || x.a.employee.startDate.localeCompare(y.a.employee.startDate));
  });

  protected readonly counts = computed(() => {
    const byMovement = this.rows().filter((r) => !this.movement() || r.a.employee.movement === this.movement());
    return {
      all: byMovement.length,
      failing: byMovement.filter((r) => r.started === 'failing').length,
      unconfirmed: byMovement.filter((r) => r.started === 'unconfirmed').length,
      ok: byMovement.filter((r) => r.started === 'ok').length,
    };
  });

  protected readonly movementChips = computed(() => {
    const m = this.store.meta()?.movementTypes ?? {};
    return Object.keys(m)
      .map((code) => ({ code, label: m[code], count: this.rows().filter((r) => r.a.employee.movement === code).length }))
      .filter((c) => c.count > 0);
  });

  protected readonly visible = computed(() =>
    this.rows().filter((r) => (!this.movement() || r.a.employee.movement === this.movement()) && (this.show() === 'all' || r.started === this.show())),
  );

  protected readonly needs = computed<NeedItem[]>(() =>
    this.rows()
      .filter((r) => r.started === 'failing')
      .map((r) => ({
        id: r.a.employee.caseId,
        severity: 'HIGH' as const,
        title: `${r.a.employee.name}: not started correctly`,
        why: r.missing.map((c) => c.note ?? SHORT[c.itemId]).join('; '),
        link: [],
        fragment: 'row-' + r.a.employee.caseId,
        changedAt: r.a.analyzedAt,
      })),
  );

  protected readonly kpis = [
    { key: 'all' as Show, label: 'Cases', icon: 'users' },
    { key: 'failing' as Show, label: 'Not started correctly', icon: 'alert' },
    { key: 'unconfirmed' as Show, label: 'Not confirmed yet', icon: 'dashed' },
    { key: 'ok' as Show, label: 'Started correctly', icon: 'check' },
  ];

  constructor() {
    this.live.on('case.updated').pipe(takeUntilDestroyed()).subscribe(() => this.cases.reload());
  }

}

const rank = (s: Started) => ({ failing: 0, unconfirmed: 1, ok: 2 })[s];
