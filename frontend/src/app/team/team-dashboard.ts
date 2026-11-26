import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { forkJoin, map, of, switchMap } from 'rxjs';
import { Api, CaseAnalysis, Finding, LEVEL_WORD, NextAction, RoleInput, RoleInputType } from '../api';
import { CAP_TEXT, ReadinessStepper } from '../dashboard/readiness-stepper';
import { MetaStore, initials } from '../meta.store';
import { LiveEvents } from '../session';
import { Flash, LiveBadge, NeedItem, NeedsYouNow, RoleInputContext, RoleInputDialog } from '../ui';

/** Practical blockers a Line Manager can help remove (finding types). */
const BLOCKER_TYPES = ['ACCESS_INCOMPLETE', 'UNANSWERED_REQUEST', 'MISSING_PROJECT', 'UNVERIFIED_STATUS'];
const SENT_KEY = 'onb.team.sent';
const INPUT_WORD: Partial<Record<RoleInputType, string>> = { BLOCKER_RESOLVED: 'Blocker marked resolved', ROLE_CONFIRMED: 'Project and role confirmed' };

interface Sent {
  input: RoleInput;
  label: string;
  acknowledged: boolean;
}

interface Member {
  a: CaseAnalysis;
  initials: string;
  cap: string | null;
  blockers: Finding[];
  actions: NextAction[];
  ctx: RoleInputContext;
}

function capOf(a: CaseAnalysis): string | null {
  if (!a.employee.project) return CAP_TEXT.R1;
  if (a.employee.trackerStatus.toLowerCase() === 'blocked' && a.readiness.suggestedLevel === 'CANNOT_ASSESS') return CAP_TEXT.R2;
  return a.blocked ? CAP_TEXT.R5 : null;
}

/**
 * dashboard/line-manager (#71): the Line Manager's own team. A card per person with the readiness workflow, risk and last update; the
 * practical blockers they can remove; "Mark blocker resolved" (note required) and "Confirm project and role". Each
 * input shows "Sent to PMO" until the PMO acknowledges it (live `input.acknowledged`). Only their team: cases whose
 * tracker manager is the signed-in user; if none, every case the server allows, with a note saying so.
 */
@Component({
  selector: 'app-team-dashboard',
  imports: [DatePipe, Flash, LiveBadge, NeedsYouNow, ReadinessStepper, RoleInputDialog],
  templateUrl: './team-dashboard.html',
})
export class TeamDashboard {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  protected readonly live = inject(LiveEvents);
  protected readonly word = LEVEL_WORD;

  /** The signed-in Line Manager's name, as the tracker's "Manager" column would spell it. */
  protected readonly manager = computed(() => this.store.me()?.displayName ?? null);
  /**
   * The people whose tracker row names this manager. When no row does (e.g. a generic demo login), every case the
   * server lets this user see is shown instead, and the page says so (`linked` = false).
   */
  protected readonly team = rxResource({
    params: () => this.manager(),
    stream: ({ params: manager }) =>
      this.api.cases().pipe(
        switchMap((list) => {
          const mine = list.filter((c) => c.manager === manager);
          const shown = mine.length ? mine : list;
          return (shown.length ? forkJoin(shown.map((c) => this.api.case(c.caseId))) : of([] as CaseAnalysis[])).pipe(
            map((cases) => ({ cases, linked: mine.length > 0 })),
          );
        }),
      ),
  });
  protected readonly linked = computed(() => (this.team.hasValue() ? this.team.value().linked : true));

  protected readonly members = computed<Member[]>(() => {
    if (!this.team.hasValue()) return [];
    const levels = this.store.levels();
    return this.team.value().cases
      .map((a) => {
        const blockers = a.findings.filter((f) => BLOCKER_TYPES.includes(f.type));
        return {
          a,
          initials: initials(a.employee.name),
          cap: capOf(a),
          blockers,
          actions: a.actions.filter((x) => x.ownerRole === 'LINE_MANAGER'),
          ctx: { employeeName: a.employee.name, findings: blockers.map((f) => ({ id: f.id, title: f.title })), project: a.employee.project, levels },
        };
      })
      .sort((x, y) => riskRank(x.a.risk) - riskRank(y.a.risk) || x.a.employee.name.localeCompare(y.a.employee.name));
  });

  protected readonly needs = computed<NeedItem[]>(() => {
    const out: NeedItem[] = [];
    for (const m of this.members()) {
      const first = m.a.employee.name.split(' ')[0];
      const linked = new Set(m.actions.flatMap((x) => x.linkedFindingIds));
      for (const x of m.actions) {
        out.push({ id: x.id, severity: x.priority, title: x.action, why: `${first} · yours to do, ${this.store.dueText(x.dueDate).text}`, link: [], fragment: 'member-' + m.a.employee.caseId, changedAt: m.a.analyzedAt });
      }
      for (const f of m.blockers.filter((b) => !linked.has(b.id))) {
        out.push({ id: f.id, severity: f.severity, title: `${first}: ${f.title}`, why: this.store.findingType(f.type), link: [], fragment: 'member-' + m.a.employee.caseId, changedAt: m.a.analyzedAt });
      }
    }
    const order = { HIGH: 0, MEDIUM: 1, LOW: 2 };
    return out.sort((a, b) => order[a.severity ?? 'LOW'] - order[b.severity ?? 'LOW']);
  });

  /** Inputs sent from this page, until the PMO acknowledges them. Kept for the browser tab. */
  protected readonly sent = signal<Sent[]>(JSON.parse(sessionStorage.getItem(SENT_KEY) ?? '[]'));
  protected sentFor(caseId: string): Sent[] {
    return this.sent().filter((s) => s.input.caseId === caseId);
  }

  constructor() {
    this.live.on('case.updated').pipe(takeUntilDestroyed()).subscribe((e) => {
      if (this.members().some((m) => m.a.employee.caseId === e.data.caseId)) this.team.reload();
    });
    this.live.on('input.acknowledged').pipe(takeUntilDestroyed()).subscribe((e) =>
      this.updateSent((list) => list.map((s) => (s.input.id === e.data.inputId ? { ...s, acknowledged: true } : s))),
    );
  }

  protected onSent(input: RoleInput, m: Member): void {
    const label = input.type === 'BLOCKER_RESOLVED'
      ? `Resolved: ${m.blockers.find((f) => f.id === (input.payload as { findingId: string }).findingId)?.title ?? 'blocker'}`
      : (INPUT_WORD[input.type] ?? input.type);
    this.updateSent((list) => [{ input, label, acknowledged: !!input.acknowledgedAt }, ...list].slice(0, 30));
    this.team.reload();
  }

  private updateSent(fn: (list: Sent[]) => Sent[]): void {
    this.sent.update(fn);
    sessionStorage.setItem(SENT_KEY, JSON.stringify(this.sent()));
  }
}

const riskRank = (r: string) => ({ HIGH: 0, MEDIUM: 1, LOW: 2 })[r] ?? 3;
