import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, output } from '@angular/core';
import { LucideCheck, LucideCircleDashed, LucideUserRound } from '@lucide/angular';
import { AccessRecord, AccessState, Fact } from '../api';
import { MetaStore } from '../meta.store';

/** The access life-cycle from access-states.json. Only USABLE completes an account. */
export const ACCESS_STEPS: readonly { state: AccessState; label: string }[] = [
  { state: 'REQUESTED', label: 'Requested' },
  { state: 'APPROVED', label: 'Approved' },
  { state: 'PROVISIONED', label: 'Provisioned' },
  { state: 'USABLE', label: 'Usable' },
];

/** What each evidence signal proves, mirrored from domain AccessSignal: "active" only proves Provisioned (A5). */
const SIGNAL_REACHES: Record<string, AccessState> = {
  REQUESTED: 'REQUESTED', PENDING: 'REQUESTED', AWAITING_APPROVAL: 'REQUESTED', NOT_PROVISIONED: 'REQUESTED',
  APPROVED: 'APPROVED', PROVISIONED: 'PROVISIONED', ACTIVE: 'PROVISIONED', USABLE: 'USABLE',
};

export const ACCESS_GAP_TEXT: Record<AccessRecord['gap'], string> = {
  NONE: 'Complete: the employee has used it',
  AWAITING_APPROVAL: 'Waiting for the application owner to approve',
  NOT_PROVISIONED: 'The account is not set up yet',
  UNCONFIRMED_USE: 'Set up, but nobody has confirmed the employee can use it',
  UNKNOWN: 'Requested, no answer yet',
};

const rank = (s: AccessState) => ACCESS_STEPS.findIndex((x) => x.state === s);

type StepStatus = 'done' | 'implied' | 'claimed' | 'todo';

interface StepView {
  state: AccessState;
  label: string;
  status: StepStatus;
  /** The evidence that first showed this step, when there is one. */
  fact: Fact | null;
  selfReported: boolean;
}

const STATUS_TEXT: Record<StepStatus, string> = {
  done: 'Done',
  implied: 'Done (implied by a later step)',
  claimed: 'Claimed, not confirmed',
  todo: 'Not yet',
};

/**
 * One system's access as four steps: Requested → Approved → Provisioned → **Usable**. Each step shows who said so and
 * when, and links its evidence. A step only the employee reported carries a "self-reported" marker, and Usable stays
 * "claimed" until the server counts the account as complete (a self-report alone never completes it, #60).
 * Status is carried by an icon and a word, never by colour alone. Pass the case's `facts` to get per-step sources;
 * without them only the record's latest update is shown.
 */
@Component({
  selector: 'app-access-stepper',
  imports: [DatePipe, LucideCheck, LucideCircleDashed, LucideUserRound],
  template: `
    @let r = record();
    <div class="access-stepper" [attr.data-system]="r.system">
      <div class="as-head">
        <h3 class="as-system" [id]="headingId()">{{ r.system }}</h3>
        <span class="tag" [class]="r.complete ? 'tag tag-ok' : r.gap === 'AWAITING_APPROVAL' || r.gap === 'NOT_PROVISIONED' ? 'tag tag-bad' : 'tag tag-warn'">
          {{ r.complete ? 'Complete' : 'Not complete' }}
        </span>
        @if (r.selfReportedOnly) {
          <span class="tag tag-info"><svg lucideUserRound [size]="12" [strokeWidth]="2.5" aria-hidden="true"></svg> Self-reported only</span>
        }
      </div>
      <p class="meta as-gap">{{ gapText[r.gap] }}</p>
      <ol class="as-steps" [attr.aria-labelledby]="headingId()">
        @for (s of steps(); track s.state) {
          <li class="as-step" [class]="'as-step as-' + s.status" [class.as-final]="s.state === 'USABLE'" [attr.data-state]="s.state">
            <span class="as-dot" aria-hidden="true">
              @switch (s.status) {
                @case ('done') { <svg lucideCheck [size]="12" [strokeWidth]="3"></svg> }
                @case ('implied') { <svg lucideCheck [size]="12" [strokeWidth]="3"></svg> }
                @case ('claimed') { <svg lucideCircleDashed [size]="12" [strokeWidth]="2.5"></svg> }
              }
            </span>
            <span class="as-label">{{ s.label }}</span>
            <span class="as-status">{{ statusText[s.status] }}</span>
            @if (s.fact; as f) {
              <span class="as-source">
                {{ store.role(f.sourceRole) }} · <time [attr.datetime]="f.date">{{ f.date | date: 'd MMM' }}</time>
                @if (s.selfReported) { <span class="tag tag-info as-self">self-reported</span> }
              </span>
              <button type="button" class="ev-chip" (click)="evidence.emit({ evidenceId: f.evidenceId, quote: f.quote })"
                      [attr.aria-label]="'Open evidence ' + f.evidenceId + ' for ' + r.system + ' ' + s.label">{{ f.evidenceId }}</button>
            } @else if (s.state === 'REQUESTED' && r.requestedOn) {
              <span class="as-source"><time [attr.datetime]="r.requestedOn">{{ r.requestedOn | date: 'd MMM' }}</time></span>
            }
          </li>
        }
      </ol>
    </div>
  `,
})
export class AccessStepper {
  protected readonly store = inject(MetaStore);
  readonly record = input.required<AccessRecord>();
  /** The case's facts; the ACCESS_STATE ones for this system give each step its source and date. */
  readonly facts = input<readonly Fact[]>([]);
  /** Asks the page to open a piece of evidence (the case page opens its evidence rail). */
  readonly evidence = output<{ evidenceId: string; quote: string }>();

  protected readonly gapText = ACCESS_GAP_TEXT;
  protected readonly statusText = STATUS_TEXT;
  protected readonly headingId = computed(() => 'access-' + this.record().system.toLowerCase().replace(/[^a-z0-9]+/g, '-'));

  protected readonly steps = computed<StepView[]>(() => {
    const r = this.record();
    const key = r.system.trim().toLowerCase();
    const facts = this.facts()
      .filter((f) => f.factType === 'ACCESS_STATE' && f.subject.trim().toLowerCase() === key && SIGNAL_REACHES[norm(f.value)])
      .slice()
      .sort((a, b) => a.date.localeCompare(b.date));
    const reached = rank(r.reached);
    return ACCESS_STEPS.map(({ state, label }, i) => {
      // The first statement that shows exactly this step; otherwise the first that shows a later one (step implied).
      const exact = facts.find((f) => SIGNAL_REACHES[norm(f.value)] === state) ?? null;
      const later = exact ?? facts.find((f) => rank(SIGNAL_REACHES[norm(f.value)]) > i) ?? null;
      let status: StepStatus = i > reached ? 'todo' : exact ? 'done' : 'implied';
      if (state === 'USABLE' && status !== 'todo' && !r.complete) status = 'claimed';
      const fact = status === 'todo' ? null : later;
      return { state, label, status, fact, selfReported: fact?.sourceRole === 'EMPLOYEE' };
    });
  });
}

const norm = (raw: string) => raw.trim().toUpperCase().replace(/[\s-]+/g, '_');
