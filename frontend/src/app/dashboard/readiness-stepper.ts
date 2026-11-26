import { Component, computed, inject, input } from '@angular/core';
import { LucideCheck, LucideLock } from '@lucide/angular';
import { CaseSummary } from '../api';
import { MetaStore } from '../meta.store';

/** The five readiness bands the coordinator reasons in; every backend level falls in exactly one. */
export const BANDS = [
  { short: "Can't assess", name: 'Cannot assess', levels: ['CANNOT_ASSESS'] },
  { short: 'Not ready', name: 'Not ready', levels: ['NOT_STARTED', 'PRE_ONBOARDING', 'SHADOWING'] },
  { short: 'Supported', name: 'Supported execution', levels: ['SUPPORTED_EXECUTION', 'PARTIALLY_READY'] },
  { short: 'With support', name: 'Ready with support', levels: ['READY_WITH_SUPPORT'] },
  { short: 'Final', name: 'Final ready', levels: ['FINAL_READY'] },
];
/** Why a readiness rule caps the level (rule ids from RuleBasedReadinessAssessor). */
export const CAP_TEXT = {
  R1: 'Capped: project or role missing, so readiness cannot be assessed (rule R1)',
  R2: 'Capped: tracker says Blocked with no stated reason or KT evidence (rule R2)',
  R5: 'Capped: access not usable, so at most Supported Execution until access is confirmed (rule R5)',
  R6: 'Capped: no technical-owner validation, so at most Ready with Support (rule R6)',
} as const;

/** The same caps as a short tag for compact rows (#100 Part 2). */
export const CAP_SHORT: Record<string, string> = {
  [CAP_TEXT.R1]: 'Capped: no project', [CAP_TEXT.R2]: 'Capped: blocked, no reason', [CAP_TEXT.R5]: 'Capped: access',
  [CAP_TEXT.R6]: 'Capped: no TL validation',
};

/**
 * Which readiness rule caps this row, from the row's flags (the full rule trail is on the case page).
 * R1 no project, R2 blocked without a reason, R5 access not usable.
 */
export function capOf(c: CaseSummary): string | null {
  if (!c.project) return CAP_TEXT.R1;
  if (c.trackerStatus.toLowerCase() === 'blocked' && c.suggestedLevel === 'CANNOT_ASSESS') return CAP_TEXT.R2;
  return c.blocked ? CAP_TEXT.R5 : null;
}

export const band = (level: string | null | undefined) => (level ? BANDS.findIndex((b) => b.levels.includes(level)) : -1);

/**
 * The readiness workflow: Cannot Assess → Not Ready → Supported Execution → Ready with Support → Final Ready, filled up
 * to the AI suggestion. A lock marks a rule cap (its reason in the tooltip and the label); a ring marks the
 * coordinator's official decision. Read by screen readers as one sentence.
 */
@Component({
  selector: 'app-readiness-stepper',
  imports: [LucideCheck, LucideLock],
  template: `
    <div class="stepper" role="img" [attr.aria-label]="label()" [title]="label()">
      <span class="stepper-level">{{ currentLabel() }}</span>
      <div class="steps">
      @for (s of steps; track $index; let i = $index) {
        <div class="step" [class.done]="i <= current()" [class.current]="i === current()" [class.decided]="i === decided()">
          <span class="step-dot">
            @if (i <= current()) { <svg lucideCheck [size]="12" [strokeWidth]="3"></svg> }
          </span>
          <span class="step-label">{{ s.short }}</span>
        </div>
      }
      </div>
      @if (cap()) {
        <span class="step-lock" [attr.data-tip]="cap()"><svg lucideLock [size]="12" [strokeWidth]="2.5"></svg></span>
      }
    </div>
  `,
})
export class ReadinessStepper {
  private readonly store = inject(MetaStore);
  /** AI-suggested level code. */
  readonly level = input.required<string>();
  /** The coordinator's official level code, if decided. */
  readonly official = input<string | null>();
  /** Why the level is capped, if a rule caps it. */
  readonly cap = input<string | null>();

  protected readonly steps = BANDS;
  protected readonly current = computed(() => band(this.level()));
  protected readonly decided = computed(() => band(this.official()));
  protected readonly currentLabel = computed(() => this.store.level(this.level()));
  protected readonly label = computed(() => {
    const parts = [`AI suggests ${this.currentLabel()}, step ${this.current() + 1} of 5`];
    if (this.official()) parts.push(`your decision: ${this.store.level(this.official())}`);
    if (this.cap()) parts.push(this.cap()!);
    return parts.join('. ') + '.';
  });
}
