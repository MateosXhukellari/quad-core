import { DatePipe } from '@angular/common';
import { Component, computed, inject, input } from '@angular/core';
import { EvidenceItem } from '../api';
import { MetaStore } from '../meta.store';
import { EVIDENCE_TYPE, EvChip } from './evidence-rail';

const DAY = 86_400_000;
const days = (from: string, to: string) => Math.round((Date.parse(to) - Date.parse(from)) / DAY);
const gapText = (n: number) => (n === 1 ? '1 day later' : `${n} days later`);

/**
 * The case's evidence as a dated sequence. Quiet periods are drawn as gaps; the last gap runs to the as-of date and is
 * flagged when the tracker row is stale, so "nobody has said anything for 24 days" is visible at a glance.
 */
@Component({
  selector: 'app-evidence-timeline',
  imports: [DatePipe, EvChip],
  template: `
    <ol class="timeline">
      @for (x of entries(); track x.item.id) {
        @if (x.gap >= 2) {
          <li class="tl-gap" [style.--gap]="x.gapSize" aria-hidden="true"><span>{{ x.gapText }}</span></li>
        }
        <li class="tl-item">
          <span class="tl-dot" aria-hidden="true"></span>
          <time class="tl-date" [attr.datetime]="x.item.date">{{ x.item.date | date: 'd MMM' }}</time>
          <div class="tl-body">
            <p class="tl-title">{{ x.item.title }} <app-ev [id]="x.item.id" />
              @if (x.human) { <span class="origin origin-human" title="Entered in the app by a signed-in stakeholder; no AI involved">Human input · {{ store.role(x.item.fromRole) }}</span> }</p>
            <p class="meta">{{ x.typeLabel }} from {{ store.role(x.item.fromRole) }}@if (x.item.toRole !== 'UNKNOWN') { to {{ store.role(x.item.toRole) }}}</p>
          </div>
        </li>
      }
      @if (end(); as e) {
        @if (e.gap >= 1) {
          <li class="tl-gap" [class.tl-gap-stale]="stale()" [style.--gap]="e.gapSize">
            <span>@if (stale()) {<strong>No update for {{ e.gap }} days.</strong> The tracker row is stale; ask the owner for a status.} @else {{{ e.gap === 1 ? '1 day' : e.gap + ' days' }} since the last evidence}</span>
          </li>
        }
        <li class="tl-item tl-now">
          <span class="tl-dot" aria-hidden="true"></span>
          <time class="tl-date" [attr.datetime]="e.asOf">{{ e.asOf | date: 'd MMM' }}</time>
          <div class="tl-body"><p class="tl-title">As of today</p><p class="meta">The date this analysis is evaluated at</p></div>
        </li>
      }
    </ol>
  `,
})
export class EvidenceTimeline {
  protected readonly store = inject(MetaStore);
  readonly evidence = input.required<EvidenceItem[]>();
  readonly stale = input(false);

  protected readonly entries = computed(() => {
    const sorted = [...this.evidence()].sort((a, b) => a.date.localeCompare(b.date) || a.id.localeCompare(b.id));
    return sorted.map((item, i) => {
      const gap = i ? days(sorted[i - 1].date, item.date) : 0;
      // Role inputs (#60, EV-IN-n) and main's technical validations / blocker notes (TV-n, LM-n) come from people.
      const human = /^(EV-IN-|TV-|LM-)/.test(item.id);
      return { item, gap, gapText: gapText(gap), gapSize: Math.min(gap, 30), typeLabel: EVIDENCE_TYPE[item.type] ?? 'Evidence', human };
    });
  });

  protected readonly end = computed(() => {
    const asOf = this.store.meta()?.referenceDate;
    const last = this.entries().at(-1)?.item.date;
    if (!asOf || !last) {
      return null;
    }
    const gap = days(last, asOf);
    return { asOf, gap, gapSize: Math.min(gap, 30) };
  });
}
