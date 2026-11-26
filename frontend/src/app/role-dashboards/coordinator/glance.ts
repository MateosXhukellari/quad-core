import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CaseStore } from '../../meta.store';
import { BANDS, band } from '../../dashboard/readiness-stepper';

/** Circumference of the donut ring (r = 48). */
const RING = 2 * Math.PI * 48;

/** One open-actions group per owner role, as Today's Chase list shows it. */
export interface ChaseGroup { role: string; label: string; n: number; overdue: number }

/**
 * Readiness at a glance (#100): one donut (how many are ready), the pipeline bar (where everyone is, Missing data
 * first) and Waiting-on bars (who holds the open actions). Hand-built SVG/CSS on the tokens; each has a text equivalent.
 */
@Component({
  selector: 'app-today-glance',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  templateUrl: './glance.html',
  styleUrl: './glance.css',
})
export class TodayGlance {
  private readonly caseStore = inject(CaseStore);
  protected readonly cases = this.caseStore.cases;
  readonly chase = input.required<ChaseGroup[]>();
  readonly owner = input<string>();
  readonly state = input.required<'ok' | 'error' | 'loading'>();
  readonly retry = output<void>();

  protected readonly ring = RING;
  protected readonly total = computed(() => this.caseStore.list().length);
  protected readonly ready = computed(() => this.caseStore.list().filter((c) => band(c.suggestedLevel) >= 3).length);
  protected readonly pipeline = computed(() =>
    BANDS.map((b, i) => ({ i, name: i === 0 ? 'Missing data' : b.name, n: this.caseStore.list().filter((c) => b.levels.includes(c.suggestedLevel)).length }))
      .filter((s) => s.n > 0),
  );
  protected readonly pipelineLabel = computed(() => 'Readiness pipeline: ' + this.pipeline().map((s) => `${s.name} ${s.n}`).join(', ') + '.');
  protected readonly chaseMax = computed(() => Math.max(1, ...this.chase().map((g) => g.n)));

  protected focus(id: string): void {
    setTimeout(() => document.getElementById(id)?.focus({ preventScroll: true }));
  }
}
