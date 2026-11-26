import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { CaseSummary } from '../api';
import { MetaStore, initials } from '../meta.store';

/** The tracker counts a row as stale after this many days without an update. */
const STALE_DAYS = 14;

/**
 * "Is it getting stale?" (#100): one dot per case on a days-since-last-tracker-update axis, with the 14-day stale line.
 * The figure's label lists every person and their days (the text equivalent); the matrix above links to the cases.
 */
@Component({
  selector: 'app-stale-strip',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="strip" role="img" [attr.aria-label]="summary()" [style.height.px]="30 + lanes() * 24">
      <span class="axis" aria-hidden="true"></span>
      <span class="line" [style.left.%]="thresholdLeft()" aria-hidden="true"><span class="line-label">{{ threshold }} days: stale</span></span>
      @for (d of dots(); track d.c.caseId) {
        <span class="sdot" [class.stale]="d.days >= threshold" [style.left.%]="d.left" [style.--lane]="d.lane" aria-hidden="true"
              [title]="d.c.employee + ', ' + d.days + ' days since the last tracker update'">{{ d.initials }}</span>
      }
    </div>
    <p class="scale meta" aria-hidden="true"><span>today</span><span>{{ max() }} days ago</span></p>
  `,
  styles: `
    .strip { position: relative; margin: var(--s-2) 14px 0; }
    .axis { position: absolute; left: 0; right: 0; bottom: 10px; height: 2px; background: var(--line); }
    .line { position: absolute; top: 0; bottom: 4px; width: 0; border-left: 2px dashed var(--line-strong); }
    .line-label { position: absolute; top: 0; left: 6px; white-space: nowrap; font-size: var(--t-xs); color: var(--ink-600); }
    .sdot {
      position: absolute; bottom: calc(14px + var(--lane) * 24px); transform: translateX(-50%); display: grid; place-items: center;
      width: 22px; height: 22px; border-radius: 50%; background: var(--surface); border: 1px solid var(--line-strong); color: var(--ink-900);
      font-size: 10px; font-weight: 600; text-decoration: none;
    }
    .sdot.stale { border: 2px solid var(--risk-medium); }
    .scale { display: flex; justify-content: space-between; margin: 2px 0 0; font-size: var(--t-xs); }
  `,
})
export class StaleStrip {
  private readonly store = inject(MetaStore);
  readonly cases = input.required<CaseSummary[]>();
  protected readonly threshold = STALE_DAYS;
  private readonly days = computed(() =>
    this.cases().map((c) => ({ c, initials: initials(c.employee), days: Math.max(0, -(this.store.daysFromAsOf(c.lastUpdate) ?? 0)) })).sort((a, b) => a.days - b.days),
  );
  protected readonly max = computed(() => Math.max(STALE_DAYS + 7, ...this.days().map((d) => d.days)));
  protected readonly thresholdLeft = computed(() => (STALE_DAYS / this.max()) * 100);
  /** Dots within 2 days of each other stack in lanes so none hides another. */
  protected readonly dots = computed(() => {
    const lanes: number[] = [];
    return this.days().map((d) => {
      let lane = lanes.findIndex((last) => d.days - last > 2);
      if (lane < 0) lane = lanes.length;
      lanes[lane] = d.days;
      return { ...d, lane, left: (d.days / this.max()) * 100 };
    });
  });
  protected readonly lanes = computed(() => Math.max(1, ...this.dots().map((d) => d.lane + 1)));
  protected readonly summary = computed(() =>
    'Days since the last tracker update, stale after 14: ' + this.days().map((d) => `${d.c.employee} ${d.days}`).join(', ') + '.',
  );
}
