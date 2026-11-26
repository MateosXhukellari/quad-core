import { DatePipe } from '@angular/common';
import { Component, computed, inject, isDevMode } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { of } from 'rxjs';
import { AccessRecord, Api, CaseAnalysis, ChecklistResult } from '../api';
import { EvidencePanel } from '../case-page/evidence-panel';
import { EvidenceRail } from '../case-page/evidence-rail';
import { MetaStore } from '../meta.store';
import { LiveEvents, MeStore } from '../session';
import { AccessStepper, LiveBadge, NeedItem, NeedsYouNow, RoleInputContext, RoleInputDialog } from '../ui';

/** Checklist items about knowledge transfer and learning (checklist.json). */
const KT_ITEMS = ['C06', 'C07', 'C08', 'C09', 'C10'];
const CHECK_WORD: Record<ChecklistResult['status'], string> = { CONFIRMED: 'Done', MISSING: 'Missing', UNKNOWN: 'Not known yet' };

/**
 * /me (#69): the employee's own onboarding. Role, contacts, access per system (with "I can use this system"), KT and
 * learning, what is pending, and a way to ask the PMO. Only their own case: the server enforces it (#59).
 */
@Component({
  selector: 'app-my-onboarding',
  imports: [DatePipe, AccessStepper, LiveBadge, NeedsYouNow, RoleInputDialog, EvidencePanel],
  providers: [EvidenceRail],
  templateUrl: './my-onboarding.html',
})
export class MyOnboarding {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  protected readonly session = inject(MeStore);
  protected readonly live = inject(LiveEvents);
  protected readonly rail = inject(EvidenceRail);

  protected readonly caseId = computed(() => this.session.me()?.caseId ?? null);
  protected readonly analysis = rxResource({
    params: () => this.caseId(),
    stream: ({ params: id }) => (id ? this.api.case(id) : of(null as CaseAnalysis | null)),
  });
  protected readonly a = computed(() => (this.analysis.hasValue() ? this.analysis.value() : null));
  protected readonly firstName = computed(() => (this.session.me()?.name ?? '').split(' ')[0]);

  protected readonly ctx = computed<RoleInputContext>(() => {
    const a = this.a();
    return { employeeName: a?.employee.name ?? '', systems: a?.access.map((r) => r.system) ?? [] };
  });

  protected readonly incomplete = computed(() => this.a()?.access.filter((r) => !r.complete) ?? []);
  protected readonly ready = computed(() => (this.a()?.access ?? []).filter((r) => r.complete).length);

  /** What the employee can do something about right now: accounts to try, their own actions, missing basics. */
  protected readonly needs = computed<NeedItem[]>(() => {
    const a = this.a();
    if (!a) return [];
    const out: NeedItem[] = [];
    for (const r of a.access.filter((x) => x.gap === 'UNCONFIRMED_USE')) {
      out.push({ id: 'use-' + r.system, severity: 'HIGH', title: `Check you can use ${r.system}`, why: 'Access Support set it up, but nobody has confirmed it works for you. Try it, then tell us.', link: [], fragment: 'access' });
    }
    for (const act of a.actions.filter((x) => x.ownerRole === 'EMPLOYEE')) {
      out.push({ id: act.id, severity: act.priority, title: act.action, why: this.store.dueText(act.dueDate).text, link: [], fragment: 'pending' });
    }
    if (!a.employee.project) {
      out.push({ id: 'no-project', severity: 'MEDIUM', title: 'Your project is not recorded yet', why: 'Ask the PMO which project you join, so your access and KT can be planned.', link: [], fragment: 'ask' });
    }
    return out;
  });

  protected readonly waiting = computed(() => (this.a()?.actions ?? []).filter((x) => x.ownerRole !== 'EMPLOYEE'));
  protected readonly mine = computed(() => (this.a()?.actions ?? []).filter((x) => x.ownerRole === 'EMPLOYEE'));
  protected readonly kt = computed(() => (this.a()?.checklist ?? []).filter((c) => KT_ITEMS.includes(c.itemId)));
  protected readonly ktGap = computed(() => (this.a()?.findings ?? []).find((f) => f.type === 'NO_KT_EVIDENCE') ?? null);
  protected readonly readinessDate = computed(() => (this.a()?.checklist ?? []).find((c) => c.itemId === 'C08') ?? null);
  protected readonly validated = computed(() => (this.a()?.checklist ?? []).find((c) => c.itemId === 'C09')?.status === 'CONFIRMED');
  protected readonly checkWord = CHECK_WORD;
  protected readonly isDev = isDevMode();

  constructor() {
    // Re-analysed elsewhere (an input, a decision): reload our case.
    this.live.on('case.updated').pipe(takeUntilDestroyed()).subscribe((e) => {
      if (e.data.caseId === this.caseId()) this.analysis.reload();
    });
  }

  protected openEvidence(ev: { evidenceId: string; quote: string }): void {
    this.rail.open(ev.evidenceId, ev.quote, document.activeElement);
  }

  protected trackSystem = (r: AccessRecord) => r.system;
}
