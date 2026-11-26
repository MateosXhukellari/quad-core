import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api, CaseAnalysis, CoordinatorDecision, Severity } from '../api';
import { MetaStore, ToastStore, headline } from '../meta.store';
import { CAP_SHORT } from '../dashboard/readiness-stepper';
import { OriginBadge } from './ai-trace';
import { CitedText, EvChip } from './evidence-rail';

const RANK: Record<Severity, number> = { HIGH: 0, MEDIUM: 1, LOW: 2 };

/**
 * The AI brief (#100): what the copilot found, what it suggests (as a diff against the tracker), the single next step,
 * how sure it is and what it couldn't verify, then Accept / Override. Only data the API returns; the origin badge
 * says when the text is rule-based because the AI was unavailable.
 */
@Component({
  selector: 'app-ai-brief',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, OriginBadge, CitedText, EvChip],
  template: `
    @let a = analysis();
    <section class="brief" aria-labelledby="brief-h">
      <header class="brief-head">
        <h2 id="brief-h">Copilot brief</h2>
        <span class="brief-ai">AI · {{ model() }}</span>
        <app-origin [origin]="a.readiness.rationaleOrigin" />
      </header>

      <div class="brief-grid">
        <div class="brief-block">
          <h3>What it found</h3>
          @if (found().length) {
            <ul class="found">
              @for (f of found(); track f.key) {
                <li><span class="sev-dot" [class.high]="f.severity === 'HIGH'" aria-hidden="true"></span>{{ f.text }}
                  @for (ev of f.evidence; track ev) { <app-ev [id]="ev" /> }</li>
              }
            </ul>
          } @else {
            <p class="meta">No gaps or conflicts found.</p>
          }
        </div>

        <div class="brief-block">
          <h3>What it suggests</h3>
          <p class="diff">
            <span><span class="meta">Tracker</span> “{{ a.employee.trackerStatus }}”</span>
            <span class="diff-arrow" aria-label="AI suggests">→</span>
            <strong>{{ a.readiness.suggestedLevel === 'CANNOT_ASSESS' ? 'Missing data: cannot assess' : store.level(a.readiness.suggestedLevel) }}</strong>
            @if (capShort()) { <span class="tag">{{ capShort() }}</span> }
          </p>
          <dl class="kv">
            @if (next(); as n) {
              <dt>Next step</dt><dd><strong>{{ n.title }}</strong> <span class="meta">· {{ n.owner }} · {{ n.due }}</span></dd>
            }
            <dt>How sure</dt><dd>{{ confidence() }}: <app-cited [text]="a.readiness.basis" /></dd>
            @if (a.readiness.missingEvidence.length) {
              <dt>Couldn't verify</dt><dd class="clamp" [title]="a.readiness.missingEvidence.join('; ')">{{ a.readiness.missingEvidence.join('; ') }}</dd>
            }
          </dl>
        </div>
      </div>

      <footer class="brief-foot">
        <span class="meta">The AI suggests; you decide.</span>
        @if (official(); as o) {
          <span>Your decision: <strong>{{ o.decidedLevel ? store.level(o.decidedLevel) : 'more info requested' }}</strong>
            <span class="meta"> by {{ o.decidedBy }}</span></span>
          <a class="btn btn-quiet btn-sm" [routerLink]="[]" fragment="decision">Change decision</a>
        } @else if (store.can('decisions:write')) {
          @if (a.readiness.suggestedLevel !== 'CANNOT_ASSESS') {
            <button type="button" class="btn btn-sm" (click)="accept()" [disabled]="busy()">{{ busy() ? 'Accepting…' : 'Accept ' + store.level(a.readiness.suggestedLevel) }}</button>
          } @else {
            <a class="btn btn-sm" [routerLink]="[]" fragment="decision">Request info</a>
          }
          <a class="btn btn-quiet btn-sm" [routerLink]="[]" fragment="decision">Override…</a>
        } @else {
          <span class="meta">Not decided yet by the coordinator.</span>
        }
      </footer>
    </section>
  `,
  styles: `
    .brief { margin: var(--s-4) 0; padding: var(--s-4) var(--s-5); background: var(--info-bg); border: 1px solid var(--line); border-left: 3px solid var(--info); border-radius: var(--radius-lg); }
    .brief-head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--s-2); margin-bottom: var(--s-3); }
    .brief-ai { padding: 0 6px; border-radius: 4px; background: var(--surface); color: var(--info); font-family: var(--font-mono); font-size: var(--t-xs); font-weight: 600; line-height: 1.6; border: 1px solid currentColor; }
    .brief-grid { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: var(--s-3) var(--s-6); }
    h3 { font-size: var(--t-sm); font-weight: 600; color: var(--ink-600); margin-bottom: var(--s-1); }
    .found { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--s-1); font-size: var(--t-sm); }
    .found li { display: flex; flex-wrap: wrap; align-items: center; gap: 2px var(--s-1); }
    .sev-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--ink-500); margin-right: var(--s-1); }
    .sev-dot.high { background: var(--risk-high); }
    .brief-block p { font-size: var(--t-sm); line-height: 1.45; }
    .brief-block p + p { margin-top: var(--s-1); }
    .diff { display: flex; flex-wrap: wrap; align-items: baseline; gap: var(--s-1) var(--s-2); font-size: var(--t-md) !important; }
    .kv { display: grid; grid-template-columns: 7rem minmax(0, 1fr); gap: 2px var(--s-3); margin: var(--s-2) 0 0; font-size: var(--t-sm); }
    .kv dt { color: var(--ink-600); }
    .kv dd { margin: 0; min-width: 0; }
    .diff-arrow { color: var(--info); font-weight: 600; }
    .clamp { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .brief-foot { display: flex; flex-wrap: wrap; align-items: center; gap: var(--s-2) var(--s-3); margin-top: var(--s-3); padding-top: var(--s-3); border-top: 1px solid var(--line); }
    .brief-foot > .meta:first-child { margin-right: auto; }
    @media (max-width: 760px) { .brief-grid { grid-template-columns: minmax(0, 1fr); } .clamp { white-space: normal; } }
  `,
})
export class AiBrief {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);
  private readonly toasts = inject(ToastStore);
  readonly analysis = input.required<CaseAnalysis>();
  readonly official = input<CoordinatorDecision | null>(null);
  /** The rule cap (full sentence), shown short. */
  readonly cap = input<string | null>(null);
  readonly decided = output<void>();
  protected readonly busy = signal(false);

  protected readonly model = computed(() => {
    const m = this.store.meta();
    return !m ? '…' : m.aiOnline ? m.aiModel : 'offline fixtures';
  });
  protected readonly capShort = computed(() => (this.cap() ? CAP_SHORT[this.cap()!] ?? this.cap() : null));
  protected readonly confidence = computed(() => ({ HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' })[this.analysis().readiness.confidence]);

  /** Up to 3: conflicts first, then findings, most severe first. */
  protected readonly found = computed(() => {
    const a = this.analysis();
    return [
      ...a.conflicts.map((c) => ({ key: c.id, severity: c.severity, text: `${c.subject}: sources disagree`, evidence: [c.winning.evidenceId, ...c.rejected.map((r) => r.evidenceId)] })),
      ...a.findings.map((f) => ({ key: f.id, severity: f.severity, text: f.title, evidence: f.evidenceIds })),
    ]
      .map((x, i) => ({ ...x, i }))
      .sort((x, y) => RANK[x.severity] - RANK[y.severity] || x.i - y.i)
      .slice(0, 3);
  });

  /** The single highest-priority action, as a short headline. */
  protected readonly next = computed(() => {
    const top = [...this.analysis().actions].sort((x, y) => RANK[x.priority] - RANK[y.priority] || x.dueDate.localeCompare(y.dueDate))[0];
    return top ? { title: headline(top.action), owner: top.ownerName ?? top.ownerLabel, due: this.store.dueText(top.dueDate).text } : null;
  });

  protected accept(): void {
    const a = this.analysis();
    this.busy.set(true);
    this.api.decide(a.employee.caseId, { type: 'ACCEPT', overrideLevel: null, reason: '', decidedBy: this.store.me()?.displayName ?? 'Coordinator' }).subscribe({
      next: () => {
        this.busy.set(false);
        this.toasts.show(`Accepted ${this.store.level(a.readiness.suggestedLevel)} for ${a.employee.name}. It is now the official readiness.`);
        this.decided.emit();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.toasts.show(
          e.status === 0 || e.status >= 500
            ? "Can't record the decision: the server on :8080 did not answer. Is the backend running?"
            : `Can't record the decision: ${e.error?.detail ?? `error ${e.status}`}.`,
          'error',
        );
      },
    });
  }
}
