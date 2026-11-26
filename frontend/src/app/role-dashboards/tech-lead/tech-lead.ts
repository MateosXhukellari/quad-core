import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { forkJoin, of } from 'rxjs';
import { Api, CaseAnalysis, Claim, LEVEL_WORD } from '../../api';
import { CaseStore, MetaStore } from '../../meta.store';
import { ReadinessStepper, band } from '../../dashboard/readiness-stepper';
import { RoleInput } from '../../case-page/role-input';
import { LiveEvents, changedCases } from '../live';
import { LiveBadge } from '../live-badge';

/** Human validation evidence: main's technical validations (TV-n) and role inputs from #60 (EV-IN-n). */
const VALIDATION = /^(TV-|EV-IN-)/;

/**
 * Technical Lead (#67): the validation queue (cases waiting on technical-owner validation, checklist C09, or with a
 * technical-readiness conflict), the claims side by side with their evidence, and the existing validation form from
 * the case page (one TL-validation form in the app, #24). The coordinator still makes the official decision.
 */
@Component({
  selector: 'app-tech-lead',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DatePipe, ReadinessStepper, RoleInput, LiveBadge],
  templateUrl: './tech-lead.html',
  styleUrl: './tech-lead.css',
})
export class TechLead {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  private readonly caseStore = inject(CaseStore);
  private readonly live = inject(LiveEvents);

  /** ?case= (withComponentInputBinding): the case open in the detail panel. */
  readonly case = input<string>();

  protected readonly word = LEVEL_WORD;
  protected readonly changed = changedCases(this.live);
  /** One request per case, all in parallel, once the list is known. */
  protected readonly analyses = rxResource({
    // A string, so a list reload with the same cases does not restart (and blank) the analyses.
    params: () => (this.caseStore.cases.hasValue() ? this.caseStore.list().map((c) => c.caseId).join(',') : undefined),
    stream: ({ params }) => (params ? forkJoin(params.split(',').map((id) => this.api.case(id))) : of([] as CaseAnalysis[])),
  });
  private readonly all = computed(() => (this.analyses.hasValue() ? this.analyses.value() : []));

  protected readonly rows = computed(() =>
    this.all()
      .map((a) => {
        const c09 = a.checklist.find((x) => x.itemId === 'C09');
        const conflict = a.conflicts.find((x) => x.domain === 'TECHNICAL_READINESS') ?? null;
        const official = this.caseStore.list().find((c) => c.caseId === a.employee.caseId)?.officialLevel ?? null;
        const validations = a.evidence.filter((e) => VALIDATION.test(e.id) && /TECH/.test(e.fromRole));
        return {
          a, id: a.employee.caseId, conflict, official, lastValidation: validations.at(-1) ?? null,
          validated: c09?.status === 'CONFIRMED',
          // At Supported Execution or above, only a technical validation can move the case further.
          waiting: c09?.status !== 'CONFIRMED' && (!!conflict || band(a.readiness.suggestedLevel) >= 2),
        };
      })
      .sort((x, y) => x.a.employee.startDate.localeCompare(y.a.employee.startDate)),
  );

  protected readonly queue = computed(() => this.rows().filter((r) => r.waiting));
  protected readonly later = computed(() => this.rows().filter((r) => !r.waiting && !r.validated));
  protected readonly mine = computed(() => this.rows().filter((r) => r.lastValidation));

  /** The case in the detail panel: ?case=, else the first in the queue. */
  protected readonly selected = computed(() => {
    const rows = this.rows();
    const r = rows.find((x) => x.id === this.case()) ?? this.queue()[0] ?? null;
    if (!r) return null;
    const a = r.a;
    const claims: { claim: Claim; verdict: 'Wins' | 'Agrees' | 'Overruled' }[] = r.conflict
      ? [
          { claim: r.conflict.winning, verdict: 'Wins' },
          ...r.conflict.supporting.map((claim) => ({ claim, verdict: 'Agrees' as const })),
          ...r.conflict.rejected.map((claim) => ({ claim, verdict: 'Overruled' as const })),
        ]
      : [];
    return {
      ...r,
      claims,
      caps: a.readiness.rulesApplied.filter((x) => /cap|R6|validation/i.test(x)),
      kt: a.checklist.filter((x) => /KT|shadow|execution|validat/i.test(x.label)),
    };
  });

  constructor() {
    // Live: a validation or decision anywhere re-fetches the list, and with it the analyses.
    this.live
      .on('case.updated', 'decision.recorded', 'open')
      .pipe(takeUntilDestroyed())
      .subscribe(() => {
        this.caseStore.cases.reload();
        this.analyses.reload();
      });
  }

  protected readonly listError = computed(() => !!this.caseStore.cases.error());

  protected retry(): void {
    this.caseStore.cases.reload();
    this.analyses.reload();
  }

  /** The case page's validation form returns the re-analysed case: show it at once, then refresh the list. */
  protected validated(a: CaseAnalysis): void {
    if (this.analyses.hasValue()) this.analyses.set(this.analyses.value().map((x) => (x.employee.caseId === a.employee.caseId ? a : x)));
    this.caseStore.cases.reload();
  }
}
