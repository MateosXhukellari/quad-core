import { Component, computed, inject, input } from '@angular/core';
import { Claim, Conflict, LEVEL_WORD } from '../api';
import { MetaStore } from '../meta.store';
import { CitedText, EvChip } from './evidence-rail';

/**
 * Two sources disagree: who said what, when, with which authority; which claim wins under which rule; and the
 * warning the rules attach (e.g. "Do not close onboarding").
 */
@Component({
  selector: 'app-conflict-card',
  imports: [CitedText, EvChip],
  template: `
    @let c = conflict();
    <article class="conflict" [attr.data-conflict]="c.id" [attr.aria-labelledby]="c.id + '-h'">
      <header class="conflict-head">
        <h3 [id]="c.id + '-h'">{{ c.subject }}: sources disagree</h3>
        <span class="badge" [class]="'sev-' + c.severity">{{ word[c.severity] }}</span>
        @if (c.requiresHuman) { <span class="tag tag-warn">Needs your decision</span> }
      </header>

      <div class="claims">
        @for (x of claims(); track x.claim.evidenceId + x.claim.level) {
          <section class="claim" [class]="'claim claim-' + x.kind" [attr.data-testid]="x.kind === 'win' ? 'winning-claim' : x.kind === 'lose' ? 'rejected-claim' : 'supporting-claim'"
                   [attr.aria-label]="verdict[x.kind] + ': ' + store.role(x.claim.source)">
            <p class="claim-verdict">
              @if (x.kind === 'win') {
                <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M3 8.5 6.5 12 13 4.5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>
                Wins
              } @else if (x.kind === 'agree') {
                <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M3 8h10" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>
                Agrees with the winner
              } @else {
                <svg aria-hidden="true" viewBox="0 0 16 16"><path d="m4 4 8 8M12 4l-8 8" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>
                Overruled
              }
            </p>
            <p class="claim-who">{{ store.role(x.claim.source) }}</p>
            <p class="meta">Authority rank {{ x.rank }} of {{ claims().length }} (weight {{ x.claim.weight }}), {{ x.claim.date }}</p>
            <p class="claim-level"><span class="meta">Says</span> <span class="claim-level-value">{{ store.level(x.claim.level) }}</span></p>
            <blockquote class="quote">“{{ x.claim.quote }}” <app-ev [id]="x.claim.evidenceId" [quote]="x.claim.quote" /></blockquote>
          </section>
        }
      </div>

      <p class="rule-applied"><span class="rule-code mono">Rule</span> {{ c.ruleApplied }}</p>
      @if (c.note) {
        <p class="conflict-note" role="note">
          <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M8 1.5 15 14H1L8 1.5Z" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round"/><path d="M8 6v3.5M8 11.5v.5" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>
          <span><app-cited [text]="c.note" /></span>
        </p>
      }
      @if (c.explanation) {
        <p class="explanation"><app-cited [text]="c.explanation" /><ng-content select="[slot=origin]" /></p>
      }
    </article>
  `,
})
export class ConflictCard {
  protected readonly store = inject(MetaStore);
  readonly conflict = input.required<Conflict>();
  protected readonly word = LEVEL_WORD;
  protected readonly verdict = { win: 'Wins', agree: 'Agrees', lose: 'Overruled' };

  /** Winner first, then supporting and overruled claims; rank is by authority weight across all claims. */
  protected readonly claims = computed(() => {
    const c = this.conflict();
    const all: { claim: Claim; kind: 'win' | 'agree' | 'lose' }[] = [
      { claim: c.winning, kind: 'win' },
      ...c.supporting.map((claim) => ({ claim, kind: 'agree' as const })),
      ...c.rejected.map((claim) => ({ claim, kind: 'lose' as const })),
    ];
    const weights = [...new Set(all.map((x) => x.claim.weight))].sort((a, b) => b - a);
    return all.map((x) => ({ ...x, rank: weights.indexOf(x.claim.weight) + 1 }));
  });
}
