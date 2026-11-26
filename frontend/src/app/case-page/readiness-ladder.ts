import { Component, computed, inject, input } from '@angular/core';
import { Finding, Readiness } from '../api';
import { MetaStore } from '../meta.store';
import { CitedText, EvChip } from './evidence-rail';

/** Which findings evidence a rule that caps the level (rule ids from RuleBasedReadinessAssessor). */
const CAP_EVIDENCE: Record<string, string[]> = {
  R1: ['MISSING_PROJECT'],
  R2: ['UNVERIFIED_STATUS', 'NO_KT_EVIDENCE', 'STALE_STATUS'],
  R5: ['ACCESS_INCOMPLETE'],
  R6: [],
};

const CONFIDENCE = ['LOW', 'MEDIUM', 'HIGH'] as const;

/** "R5 Access not usable → capped at Supported Execution (was …)" → { code: 'R5', text: 'Access not usable → …' }. */
function splitRule(rule: string): { code: string; text: string } {
  const m = rule.match(/^(R\d+)\s+(.*)$/);
  return m ? { code: m[1], text: m[2] } : { code: '', text: rule };
}

/**
 * The readiness ladder: every level in rank order, filled up to the AI suggestion, with the ceiling a rule imposes
 * ("Access not usable → max Supported Execution") and its evidence, plus a confidence meter with its reasons.
 */
@Component({
  selector: 'app-readiness-ladder',
  imports: [CitedText, EvChip],
  template: `
    <div class="ladder-top">
      <div>
        <p class="label-sm">AI suggests <span class="origin origin-rule" title="The level is set by rules R1 to R7 from the extracted facts; the AI only extracts facts and writes the rationale">Rule-based level</span></p>
        <p class="ladder-level">{{ suggestedLabel() }}</p>
      </div>
      <div class="confidence" [attr.data-level]="readiness().confidence">
        <p class="label-sm">Confidence</p>
        <p class="confidence-value">
          <span class="meter" aria-hidden="true">
            @for (c of confidenceSteps; track c; let i = $index) { <span class="meter-seg" [class.on]="i <= confidenceIdx()"></span> }
          </span>
          {{ confidenceText() }}
        </p>
      </div>
    </div>

    @if (steps().length) {
      <ol class="ladder" [class.ladder-none]="suggestedIdx() < 0" aria-label="Readiness levels, lowest to highest">
        @for (s of steps(); track s.code; let i = $index) {
          <li class="rung" [class.filled]="i <= suggestedIdx()" [class.current]="i === suggestedIdx()"
              [class.above-cap]="capIdx() >= 0 && i > capIdx()" [style.--i]="i">
            <span class="rung-track" aria-hidden="true"><span class="rung-bar"></span></span>
            <span class="rung-label">{{ s.label }}</span>
            @if (i === suggestedIdx()) { <span class="rung-tag tag tag-accent">Suggested</span> }
            @if (s.code === decided()) { <span class="rung-tag tag tag-ok">Your decision</span> }
            @if (i === capIdx()) { <span class="rung-tag tag tag-warn">Max for now</span> }
          </li>
        }
      </ol>
    }
    @if (suggestedIdx() < 0) {
      <p class="cannot-assess" role="note"><strong>Cannot assess.</strong> The evidence is not enough to place this person on the ladder; fix the gaps below first.</p>
    }

    <p class="basis"><app-cited [text]="readiness().basis" /></p>

    @if (caps().length) {
      <div class="caps">
        <h3>Why it is capped</h3>
        <ul class="rule-list">
          @for (c of caps(); track c.code + c.text) {
            <li>
              <span class="rule-code mono" translate="no">{{ c.code }}</span>
              <span>{{ c.plain }}
                @for (e of c.evidence; track e) { <app-ev [id]="e" /> }
              </span>
            </li>
          }
        </ul>
      </div>
    }

    @if (confidenceReasons().length || readiness().contradictingEvidence.length) {
    <div class="why-confidence">
      <h3>Why {{ confidenceText().toLowerCase() }}</h3>
      <ul class="rule-list">
        @for (r of confidenceReasons(); track r.text) {
          <li><span class="rule-code mono" translate="no">{{ r.code }}</span><span>{{ r.text }}</span></li>
        }
        @if (readiness().contradictingEvidence.length; as n) {
          <li><span class="rule-code mono">R3</span>
            <span>{{ n }} contradicting {{ n === 1 ? 'statement was' : 'statements were' }} overruled by authority
              @for (r of contradicting(); track r.evidenceId) { <app-ev [id]="r.evidenceId" [quote]="r.quote" /> }</span></li>
        }
      </ul>
      @if (readiness().missingEvidence.length) {
        <p class="raise"><strong>Would raise confidence:</strong> {{ missingText() }}</p>
      }
    </div>
    } @else if (readiness().missingEvidence.length) {
      <p class="raise"><strong>Needed before a level can be suggested:</strong> {{ missingText() }}</p>
    }
  `,
})
export class ReadinessLadder {
  private readonly store = inject(MetaStore);

  readonly readiness = input.required<Readiness>();
  readonly findings = input.required<Finding[]>();
  /** The coordinator's official level, if decided. */
  readonly decided = input<string | null | undefined>();

  protected readonly confidenceSteps = CONFIDENCE;

  /** Ladder rungs in rank order; "Cannot Assess" is not a rung. */
  protected readonly steps = computed(() => this.store.levels().filter((l) => l.code !== 'CANNOT_ASSESS'));
  protected readonly suggestedIdx = computed(() => this.steps().findIndex((s) => s.code === this.readiness().suggestedLevel));
  protected readonly suggestedLabel = computed(() => this.store.level(this.readiness().suggestedLevel));

  private readonly rules = computed(() => this.readiness().rulesApplied.map(splitRule));

  protected readonly caps = computed(() =>
    this.rules()
      .filter((r) => r.code in CAP_EVIDENCE)
      .map((r) => ({
        ...r,
        plain: r.text
          .replace(/→ cap (.+?) \(no effect at .+\)$/, '→ max $1 (already below it)')
          .replace(/→ capped at (.+?) \(was (.+)\)$/, '→ max $1 (the evidence alone says $2)')
          .replace(/→ capped at (.+)$/, '→ max $1'),
        evidence: [...new Set(this.findings().filter((f) => CAP_EVIDENCE[r.code].includes(f.type)).flatMap((f) => f.evidenceIds))],
      })),
  );

  /** The lowest ceiling named by a cap rule ("capped at X" or "cap X"). */
  protected readonly capIdx = computed(() => {
    const idx = this.caps()
      .map((c) => c.text.match(/cap(?:ped at)? (.+?)(?: \(|$)/)?.[1])
      .map((label) => this.steps().findIndex((s) => s.label === label))
      .filter((i) => i >= 0);
    return idx.length ? Math.min(...idx) : -1;
  });

  /** One chip per evidence item (several quotes may come from the same email). */
  protected readonly contradicting = computed(() => {
    const seen = new Set<string>();
    return this.readiness().contradictingEvidence.filter((r) => !seen.has(r.evidenceId) && !!seen.add(r.evidenceId));
  });

  protected readonly confidenceIdx = computed(() => CONFIDENCE.indexOf(this.readiness().confidence));
  protected readonly confidenceText = computed(() => {
    const c = this.readiness().confidence;
    return c === 'HIGH' ? 'High confidence' : c === 'MEDIUM' ? 'Medium confidence' : 'Low confidence';
  });

  protected readonly confidenceReasons = computed(() =>
    this.rules()
      .filter((r) => r.code === 'R3' || r.code === 'R7')
      .map((r) => ({
        code: r.code,
        text: r.text
          .replace(/^Base = most authoritative claim \((.+)\)$/, 'Based on the most authoritative source: $1')
          .replace(/^Base = conflict resolution \((.+)\)$/, 'Based on $1, after resolving a conflict by authority')
          .replace(/^(.+) → confidence lowered$/, 'Lowered: $1'),
      })),
  );

  protected readonly missingText = computed(() => {
    const m = this.readiness().missingEvidence;
    const first = m.slice(0, 3).map((s) => s.charAt(0).toLowerCase() + s.slice(1)).join('; ');
    return m.length > 3 ? `${first}; and ${m.length - 3} more.` : `${first}.`;
  });
}
