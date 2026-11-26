import { Component, computed, inject, input } from '@angular/core';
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
 * Compact readiness (#100 Part 2): one chip "Shadowing · 1/4" plus a tiny 4-segment bar for the bands Not ready →
 * Final, filled up to the AI suggestion. Cannot Assess is not a level: it is a grey "Missing data" tag with its reason.
 * A cap is a text tag ("Capped: access"); the coordinator's decision a "Decided" tag. The full ladder is on the case page.
 * Read by screen readers as one sentence.
 */
@Component({
  selector: 'app-readiness-stepper',
  template: `
    <span class="rchip" role="img" [attr.aria-label]="label()" [title]="label()">
      @if (current() <= 0) {
        <span class="tag">Missing data</span>
      } @else {
        <span class="rchip-label">{{ currentLabel() }} <span class="rchip-step mono">· {{ current() }}/4</span></span>
        <span class="rbar" aria-hidden="true">@for (s of steps; track $index) {<span [class.on]="$index < current()"></span>}</span>
      }
      @if (capShort()) { <span class="tag">{{ capShort() }}</span> }
      @if (official()) { <span class="tag tag-accent">Decided</span> }
    </span>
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

  protected readonly steps = BANDS.slice(1);
  protected readonly current = computed(() => band(this.level()));
  protected readonly capShort = computed(() => {
    const c = this.cap();
    return c && this.current() > 0 ? (CAP_SHORT[c] ?? 'Capped') : null;
  });
  protected readonly currentLabel = computed(() => this.store.level(this.level()));
  protected readonly label = computed(() => {
    const parts = [this.current() <= 0 ? 'Missing data: the AI cannot assess readiness yet' : `AI suggests ${this.currentLabel()}, band ${this.current()} of 4`];
    if (this.official()) parts.push(`your decision: ${this.store.level(this.official())}`);
    if (this.cap()) parts.push(this.cap()!);
    return parts.join('. ') + '.';
  });
}
