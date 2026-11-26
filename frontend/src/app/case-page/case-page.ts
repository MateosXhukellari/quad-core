import { HttpErrorResponse } from '@angular/common/http';
import { RoleInput } from './role-input';
import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, untracked } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { LucideArrowLeft, LucideCopy, LucidePrinter } from '@lucide/angular';
import { Router, RouterLink } from '@angular/router';
import { Observable, catchError, of, switchMap, throwError } from 'rxjs';
import { AccessRecord, AccessState, Api, CaseAnalysis, CaseSummary, ChecklistResult, LEVEL_WORD, NextAction } from '../api';
import { MetaStore, ToastStore } from '../meta.store';
import { CAP_TEXT } from '../dashboard/readiness-stepper';
import { AiBrief } from './ai-brief';
import { AiTrace, OriginBadge } from './ai-trace';
import { firstQuote } from './cite.pipe';
import { ConflictCard } from './conflict-card';
import { EvidencePanel } from './evidence-panel';
import { EvidenceTimeline } from './evidence-timeline';
import { CitedText, EvChip, EvidenceRail } from './evidence-rail';
import { ReadinessLadder } from './readiness-ladder';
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
const CHECKLIST_WORD: Record<ChecklistResult['status'], string> = { CONFIRMED: 'Confirmed', MISSING: 'Missing', UNKNOWN: 'Unknown' };

/**
 * Everything the coordinator needs for one employee: the readiness ladder, what is wrong, conflicts with the winning
 * source, next actions, the decision, access, evidence and checklist. Every citation opens the evidence rail.
 */
@Component({
  selector: 'app-case-page',
  imports: [RouterLink, DatePipe, LucideArrowLeft, LucideCopy, LucidePrinter, AiBrief, AiTrace, OriginBadge, EvidencePanel, EvidenceTimeline, ReviewPanel, RoleInput, ReadinessLadder, ConflictCard, CitedText, EvChip],
  providers: [EvidenceRail],
  templateUrl: './case-page.html',
})
export class CasePage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly title = inject(Title);
  protected readonly store = inject(MetaStore);
  private readonly toasts = inject(ToastStore);
  protected readonly rail = inject(EvidenceRail);

  /** Route parameter: a case id, or a first name ("leo") which is redirected to the case id. */
  readonly id = input.required<string>();
  /** Optional query parameters that open the evidence rail directly (linkable from the demo script). */
  readonly ev = input<string>();
  readonly quote = input<string>();

  protected readonly accessSteps = ACCESS_STEPS;
  protected readonly gapLabel = GAP_LABEL;
  protected readonly word = LEVEL_WORD;
  protected readonly checklistWord = CHECKLIST_WORD;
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
  /** value() throws while a resource is in error, so read it only when it has one. */
  protected readonly reviewState = computed(() => (this.review.hasValue() ? this.review.value() : undefined));
  protected readonly official = computed(() => this.reviewState()?.official ?? null);
  protected readonly firstName = computed(() => this.detail()?.employee?.name.split(' ')[0] ?? '');

  /** The first rule that caps the suggestion, for the lock on the workflow stepper. */
  protected readonly cap = computed(() => {
    const rule = this.detail()?.readiness.rulesApplied.map((r) => r.split(' ')[0]).find((id) => id in CAP_TEXT);
    return rule ? CAP_TEXT[rule as keyof typeof CAP_TEXT] : null;
  });

  /** "Today", "1 day ago", "14 days ago", counted from the dataset's as-of date (not the wall clock). */
  protected readonly lastUpdateText = computed(() => {
    const last = this.detail()?.employee?.lastUpdate;
    const ago = last ? this.store.daysFromAsOf(last) : null;
    if (ago === null) {
      return last ?? '';
    }
    return ago >= 0 ? 'Today' : ago === -1 ? '1 day ago' : `${-ago} days ago`;
  });

  /** Next actions with their due text and the findings or conflicts they come from. */
  protected readonly actions = computed(() => {
    const d = this.detail();
    if (!d) {
      return [];
    }
    const titles = new Map<string, string>([...d.findings.map((f) => [f.id, f.title] as const), ...d.conflicts.map((c) => [c.id, `${c.subject}: sources disagree`] as const)]);
    return d.actions.map((x) => ({ x, due: this.store.dueText(x.dueDate), because: x.linkedFindingIds.map((id) => titles.get(id) ?? id).join('; ') }));
  });

  constructor() {
    effect(() => {
      const ev = this.ev();
      const quote = this.quote();
      if (ev) {
        untracked(() => this.rail.open(ev, quote)); // open() reads the rail state; don't loop on it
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

  protected reached(a: AccessRecord, step: AccessState): boolean {
    if (step === 'USABLE') {
      return a.complete;
    }
    return ACCESS_STEPS.indexOf(a.reached) >= ACCESS_STEPS.indexOf(step);
  }

  /** Print stylesheet turns the page into a one-person summary (no navigation, forms or rail). */
  protected print(): void {
    window.print();
  }

  protected copy(action: NextAction): void {
    const area = document.getElementById('draft-' + action.id) as HTMLTextAreaElement | null;
    area?.closest('details')?.setAttribute('open', ''); // the fallback selects the draft, so it must be visible
    this.toasts.copy(action.draftMessage, area);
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
