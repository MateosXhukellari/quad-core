import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { Router, RouterLink } from '@angular/router';
import { Observable, catchError, of, switchMap, throwError } from 'rxjs';
import { AccessRecord, AccessState, Api, CaseAnalysis, CaseSummary, NextAction, ORIGIN_LABEL, Origin } from '../api';
import { MetaStore, ToastStore } from '../meta.store';
import { CitePipe, firstQuote } from './cite.pipe';
import { EvidencePanel, EvidenceRequest } from './evidence-panel';
import { ReviewPanel } from './review-panel';

const ACCESS_STEPS: AccessState[] = ['REQUESTED', 'APPROVED', 'PROVISIONED', 'USABLE'];

const GAP_LABEL: Record<AccessRecord['gap'], string> = {
  NONE: 'usable',
  AWAITING_APPROVAL: 'awaiting approval',
  NOT_PROVISIONED: 'not provisioned',
  UNCONFIRMED_USE: 'use not confirmed',
  UNKNOWN: 'status unknown',
};

/**
 * Everything the coordinator needs for one employee: what is wrong, conflicts with the winning source, the readiness
 * suggestion with its evidence, access, checklist and next actions. Every citation opens the evidence side panel.
 */
@Component({
  selector: 'app-case-page',
  imports: [RouterLink, CitePipe, EvidencePanel, ReviewPanel],
  templateUrl: './case-page.html',
})
export class CasePage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly title = inject(Title);
  protected readonly store = inject(MetaStore);
  private readonly toasts = inject(ToastStore);

  /** Route parameter: a case id, or a first name ("leo") which is redirected to the case id. */
  readonly id = input.required<string>();
  /** Optional query parameters that open the evidence panel directly (linkable from the demo script). */
  readonly ev = input<string>();
  readonly quote = input<string>();

  protected readonly accessSteps = ACCESS_STEPS;
  protected readonly gapLabel = GAP_LABEL;
  protected readonly firstQuote = firstQuote;

  /** One request for the case; a first name ("leo") 404s and is then resolved once via the case list. */
  protected readonly analysis = rxResource({
    params: () => this.id(),
    stream: ({ params: id }) =>
      this.api.case(id).pipe(
        catchError((e: HttpErrorResponse) => (e.status === 404 ? this.byFirstName(id) : throwError(() => e))),
      ),
  });

  /** Decisions and audit, fetched in parallel with the analysis (same route id), reloaded after a decision. */
  protected readonly review = rxResource({
    params: () => this.id(),
    stream: ({ params: id }) => this.api.review(id),
  });

  protected readonly detail = computed(() => (this.analysis.hasValue() ? this.analysis.value() : null));
  protected readonly checklistDone = computed(() => this.detail()?.checklist.filter((c) => c.status === 'CONFIRMED').length ?? 0);
  protected readonly official = computed(() => (this.review.hasValue() ? this.review.value().official : null));

  /** Evidence shown in the side panel; null when closed. */
  protected readonly selected = signal<EvidenceRequest | null>(null);

  constructor() {
    effect(() => {
      const ev = this.ev();
      if (ev) {
        this.selected.set({ evidenceId: ev, quote: this.quote() });
      }
    });
    effect(() => {
      const e = this.detail()?.employee;
      if (!e) {
        return;
      }
      this.title.setTitle(`${e.name} (${e.caseId}) · Onboarding Readiness Copilot`);
      if (e.caseId !== this.id()) {
        this.router.navigate(['/cases', e.caseId], { replaceUrl: true, queryParamsHandling: 'preserve' });
      }
    });
  }

  protected open(evidenceId: string, quote?: string | null): void {
    this.selected.set({ evidenceId, quote });
  }

  protected origin(o: Origin | null | undefined): string {
    return o ? ORIGIN_LABEL[o] : '';
  }

  protected reached(a: AccessRecord, step: AccessState): boolean {
    if (step === 'USABLE') {
      return a.complete;
    }
    return ACCESS_STEPS.indexOf(a.reached) >= ACCESS_STEPS.indexOf(step);
  }

  protected findingTitle(d: CaseAnalysis, findingId: string): string {
    return d.findings.find((f) => f.id === findingId)?.title ?? findingId;
  }

  protected copy(action: NextAction): void {
    this.toasts.copy(action.draftMessage, document.getElementById('draft-' + action.id) as HTMLTextAreaElement | null);
  }

  private byFirstName(id: string): Observable<CaseAnalysis | null> {
    return this.api.cases().pipe(
      switchMap((rows) => {
        const row = resolve(rows, id);
        return row ? this.api.case(row.caseId) : of(null);
      }),
    );
  }
}

/** Case id (any case, any letter case), else a unique first name ("leo"). */
function resolve(rows: CaseSummary[], id: string): CaseSummary | undefined {
  const key = id.trim().toLowerCase();
  const byId = rows.find((r) => r.caseId.toLowerCase() === key);
  if (byId) {
    return byId;
  }
  const byName = rows.filter((r) => r.employee.split(' ')[0].toLowerCase() === key);
  return byName.length === 1 ? byName[0] : undefined;
}
