import { HttpErrorResponse } from '@angular/common/http';
import { Component, Signal, computed, effect, inject, input, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { Router, RouterLink } from '@angular/router';
import { catchError, map, of, startWith, switchMap } from 'rxjs';
import { AccessRecord, AccessState, Api, CaseAnalysis, CaseSummary, NextAction, ORIGIN_LABEL, Origin } from '../api';
import { MetaStore } from '../meta.store';
import { CitePipe, firstQuote } from './cite.pipe';
import { EvidencePanel, EvidenceRequest } from './evidence-panel';
import { ReviewPanel } from './review-panel';

/** What the page renders: the full analysis plus the case's dashboard row (labels, mismatch, checklist counts). */
type CaseDetail = CaseAnalysis & { summary: CaseSummary };

type Load =
  | { state: 'loading' }
  | { state: 'missing' }
  | { state: 'error' }
  | { state: 'ok'; detail: CaseDetail };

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

  /** Route parameter: a case id, or a first name ("leo") which is redirected to the case id. */
  readonly id = input.required<string>();
  /** Optional query parameters that open the evidence panel directly (linkable from the demo script). */
  readonly ev = input<string>();
  readonly quote = input<string>();

  protected readonly accessSteps = ACCESS_STEPS;
  protected readonly gapLabel = GAP_LABEL;
  protected readonly firstQuote = firstQuote;

  /** Bumped after a coordinator decision so the official status in the header is re-read. */
  private readonly reload = signal(0);

  protected readonly load: Signal<Load> = toSignal(
    toObservable(computed(() => ({ id: this.id(), n: this.reload() }))).pipe(
      switchMap(({ id, n }) =>
        // The summary row comes from the (cached) case list, which also resolves a first name to a case id.
        this.api.cases().pipe(
          switchMap((rows) => {
            const summary = resolve(rows, id);
            if (!summary) {
              return of<Load>({ state: 'missing' });
            }
            return this.api.case(summary.caseId).pipe(map((analysis): Load => ({ state: 'ok', detail: { ...analysis, summary } })));
          }),
          catchError((e: HttpErrorResponse) => of<Load>({ state: e.status === 404 ? 'missing' : 'error' })),
          // Keep the page on screen while refreshing after a decision; show "loading" only on first load.
          startWith<Load>(n === 0 ? { state: 'loading' } : this.load()),
        ),
      ),
    ),
    { initialValue: { state: 'loading' } as Load },
  );

  protected readonly detail = computed(() => {
    const l = this.load();
    return l.state === 'ok' ? l.detail : null;
  });

  /** Evidence shown in the side panel; null when closed. */
  protected readonly selected = signal<EvidenceRequest | null>(null);
  protected readonly copied = signal<string | null>(null);

  constructor() {
    effect(() => {
      const ev = this.ev();
      if (ev) {
        this.selected.set({ evidenceId: ev, quote: this.quote() });
      }
    });
    effect(() => {
      const d = this.detail();
      if (!d) {
        return;
      }
      this.title.setTitle(`${d.summary.employee} (${d.summary.caseId}) · Onboarding Readiness Copilot`);
      if (d.summary.caseId !== this.id()) {
        this.router.navigate(['/cases', d.summary.caseId], { replaceUrl: true, queryParamsHandling: 'preserve' });
      }
    });
  }

  protected refresh(): void {
    this.reload.update((n) => n + 1);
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

  protected findingTitle(d: CaseDetail, findingId: string): string {
    return d.findings.find((f) => f.id === findingId)?.title ?? findingId;
  }

  protected async copy(action: NextAction): Promise<void> {
    try {
      await navigator.clipboard.writeText(action.draftMessage);
      this.copied.set(action.id);
      setTimeout(() => this.copied.update((c) => (c === action.id ? null : c)), 2500);
    } catch {
      const area = document.getElementById('draft-' + action.id) as HTMLTextAreaElement | null;
      area?.select();
    }
  }
}

/** Case id (any case), else a unique first name ("leo"). */
function resolve(rows: CaseSummary[], id: string): CaseSummary | undefined {
  const key = id.trim().toLowerCase();
  const byId = rows.find((r) => r.caseId.toLowerCase() === key);
  if (byId) {
    return byId;
  }
  const byName = rows.filter((r) => r.employee.split(' ')[0].toLowerCase() === key);
  return byName.length === 1 ? byName[0] : undefined;
}
