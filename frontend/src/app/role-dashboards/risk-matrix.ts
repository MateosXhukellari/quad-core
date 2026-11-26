import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CaseSummary, Severity } from '../api';
import { initials } from '../meta.store';
import { BANDS, band } from '../dashboard/readiness-stepper';

const RISKS: { key: Severity; label: string }[] = [
  { key: 'HIGH', label: 'High' }, { key: 'MEDIUM', label: 'Medium' }, { key: 'LOW', label: 'Low' },
];

/**
 * "Where should I intervene?" (#100): a risk × readiness matrix, one initials dot per person. High risk and not ready
 * (top left) is where to act. A real table, so the grid itself is the text equivalent; each dot links to the case.
 */
@Component({
  selector: 'app-risk-matrix',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <div class="matrix-wrap" role="region" aria-label="Risk by readiness matrix" tabindex="0">
      <table class="matrix">
        <caption class="sr-only">Cases by risk (rows) and AI-suggested readiness (columns). High risk and not ready is where to act.</caption>
        <thead><tr><td><span class="sr-only">Risk</span></td>@for (b of bands; track $index) { <th scope="col">{{ b }}</th> }</tr></thead>
        <tbody>
          @for (r of grid(); track r.key) {
            <tr [class.high]="r.key === 'HIGH'">
              <th scope="row">{{ r.label }}</th>
              @for (cell of r.cells; track $index; let col = $index) {
                <td [class.hot]="r.key === 'HIGH' && cell.length">
                  @for (c of cell; track c.caseId) {
                    <a class="dot" [routerLink]="['/cases', c.caseId]" [attr.aria-label]="c.employee + ', ' + r.label + ' risk, ' + bands[col]"
                       [attr.data-tip]="c.employee">{{ c.initials }}</a>
                  } @empty { <span class="sr-only">none</span> }
                </td>
              }
            </tr>
          }
        </tbody>
      </table>
    </div>
  `,
  styles: `
    .matrix-wrap { overflow-x: auto; overflow-y: hidden; }
    .matrix { width: 100%; min-width: 280px; border-collapse: separate; border-spacing: 3px; table-layout: fixed; }
    th { font-size: var(--t-xs); font-weight: 500; color: var(--ink-600); text-align: left; padding: 0 var(--s-1); }
    thead th { text-align: center; white-space: normal; line-height: 1.2; vertical-align: bottom; background: transparent; padding-bottom: 2px; }
    tbody th { width: 4.5rem; }
    thead td { width: 4.5rem; }
    tr.high th { color: var(--risk-high); font-weight: 600; }
    td { height: 44px; padding: 2px; background: var(--neutral-bg); border-radius: var(--radius-sm); text-align: center; vertical-align: middle; }
    td.hot { background: var(--risk-high-bg); box-shadow: inset 0 0 0 1px var(--risk-high); }
    .dot {
      display: inline-grid; place-items: center; width: 26px; height: 26px; margin: 1px; border-radius: 50%; position: relative;
      background: var(--surface); color: var(--ink-900); border: 1px solid var(--line-strong); font-size: var(--t-xs); font-weight: 600; text-decoration: none;
      transition: transform var(--dur-fast) var(--ease);
    }
    .dot::after { content: ""; position: absolute; inset: -8px; }
    .dot:hover { transform: scale(1.12); border-color: var(--accent); color: var(--accent-700); }
    .dot:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
  `,
})
export class RiskMatrix {
  readonly cases = input.required<CaseSummary[]>();
  protected readonly bands = BANDS.map((b, i) => (i === 0 ? 'Missing data' : b.short));
  protected readonly grid = computed(() =>
    RISKS.map((r) => ({
      ...r,
      cells: BANDS.map((_, i) => this.cases().filter((c) => c.risk === r.key && band(c.suggestedLevel) === i).map((c) => ({ caseId: c.caseId, employee: c.employee, initials: initials(c.employee) }))),
    })),
  );
}
