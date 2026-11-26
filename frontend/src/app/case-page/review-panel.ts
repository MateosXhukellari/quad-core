import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { catchError, map, of, switchMap } from 'rxjs';
import { Api, DecisionType, ReviewState } from '../api';
import { MetaStore } from '../meta.store';

const NAME_KEY = 'copilot.decidedBy';

const DECISION_LABEL: Record<DecisionType, string> = {
  ACCEPT: 'Accepted AI suggestion',
  OVERRIDE: 'Overrode AI suggestion',
  REQUEST_INFO: 'Requested more information',
};

/**
 * The human checkpoint: the coordinator accepts the AI suggestion, overrides it (reason required) or asks for more
 * information. Only this changes the official status. Validation is the server's (one source of truth); its message
 * is shown here.
 */
@Component({
  selector: 'app-review-panel',
  imports: [FormsModule],
  template: `
    <section id="decision" class="review">
      <h2>Coordinator decision</h2>
      <div class="official" data-testid="official-status">
        <span class="compare-label">Official status</span>
        @if (state()?.official; as o) {
          <span class="compare-value">{{ store.level(o.decidedLevel) }}</span>
          <span class="sub">{{ label[o.decisionType] }} by {{ o.decidedBy }}, {{ o.decidedAt.slice(0, 16).replace('T', ' ') }} UTC</span>
        } @else {
          <span class="compare-value">Not decided yet</span>
          <span class="sub">The AI suggestion is not official until you decide.</span>
        }
      </div>

      <form class="decision-form" (ngSubmit)="submit()" novalidate>
        <fieldset>
          <legend>Your decision on the suggestion “{{ store.level(suggestedLevel()) }}”</legend>
          <label class="choice"><input type="radio" name="type" value="ACCEPT" [(ngModel)]="type"> Accept</label>
          <label class="choice"><input type="radio" name="type" value="OVERRIDE" [(ngModel)]="type"> Override</label>
          <label class="choice"><input type="radio" name="type" value="REQUEST_INFO" [(ngModel)]="type"> Request more info</label>
        </fieldset>

        @if (type() === 'OVERRIDE') {
          <label class="field">New readiness level
            <select name="level" [(ngModel)]="level">
              <option value="">Choose a level…</option>
              @for (l of store.levels(); track l.code) {
                @if (l.code !== suggestedLevel()) { <option [value]="l.code">{{ l.label }}</option> }
              }
            </select>
          </label>
        }
        <label class="field">Reason
          @if (type() === 'OVERRIDE') { <span class="sub">(required, at least 10 characters)</span> }
          @if (type() === 'REQUEST_INFO') { <span class="sub">(required: what is needed, from whom)</span> }
          <textarea name="reason" rows="3" [(ngModel)]="reason"></textarea>
        </label>
        <label class="field">Decided by
          <input type="text" name="decidedBy" [(ngModel)]="decidedBy">
        </label>

        @if (error(); as e) { <p class="form-error" role="alert" data-testid="decision-error">{{ e }}</p> }
        @if (saved(); as s) { <p class="form-ok" role="status">{{ s }}</p> }
        <button type="submit" [disabled]="busy() || !type()">{{ busy() ? 'Saving…' : 'Record decision' }}</button>
      </form>

      @if (state(); as st) {
        @if (st.history.length) {
          <h3>Decision history</h3>
          <table class="history">
            <thead><tr><th>When (UTC)</th><th>Who</th><th>Decision</th><th>Level</th><th>AI suggested</th><th>Reason</th></tr></thead>
            <tbody>
              @for (h of st.history; track h.id) {
                <tr>
                  <td class="nowrap">{{ h.decidedAt.slice(0, 16).replace('T', ' ') }}</td>
                  <td>{{ h.decidedBy }}</td>
                  <td>{{ label[h.decisionType] }}</td>
                  <td>{{ h.decidedLevel ? store.level(h.decidedLevel) : '—' }}</td>
                  <td>{{ store.level(h.aiSuggestedLevel) }} ({{ h.aiConfidence }})</td>
                  <td>{{ h.reason || '—' }}</td>
                </tr>
              }
            </tbody>
          </table>
        }
        <details class="trace" [open]="st.audit.length > 0 && st.audit.length < 4">
          <summary>Audit log for this case ({{ st.audit.length }})</summary>
          <ul class="audit-list" data-testid="case-audit">
            @for (a of st.audit; track a.id) {
              <li><span class="nowrap sub">{{ a.at.slice(0, 19).replace('T', ' ') }}</span> <strong>{{ a.eventType }}</strong>
                by {{ a.actor }}: {{ a.details }}</li>
            } @empty { <li class="sub">Nothing recorded yet.</li> }
          </ul>
        </details>
      }
    </section>
  `,
})
export class ReviewPanel {
  private readonly api = inject(Api);
  protected readonly store = inject(MetaStore);

  readonly caseId = input.required<string>();
  readonly suggestedLevel = input.required<string>();
  /** Emitted after a decision is saved, so the page can refresh the official status. */
  readonly decided = output<void>();

  protected readonly label = DECISION_LABEL;
  protected readonly type = signal<DecisionType | ''>('');
  protected readonly level = signal('');
  protected readonly reason = signal('');
  protected readonly decidedBy = signal(localStorage.getItem(NAME_KEY) ?? 'Coordinator');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly saved = signal<string | null>(null);

  private readonly reload = signal(0);
  protected readonly state = toSignal(
    toObservable(computed(() => ({ id: this.caseId(), n: this.reload() }))).pipe(
      switchMap(({ id }) => this.api.review(id).pipe(catchError(() => of<ReviewState | null>(null)))),
    ),
  );

  protected submit(): void {
    const type = this.type();
    if (!type) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.saved.set(null);
    localStorage.setItem(NAME_KEY, this.decidedBy());
    this.api
      .decide(this.caseId(), {
        type,
        overrideLevel: type === 'OVERRIDE' ? this.level() || null : null,
        reason: this.reason(),
        decidedBy: this.decidedBy(),
      })
      .pipe(
        map(() => null),
        catchError((e: HttpErrorResponse) =>
          of(e.status === 400 && e.error?.detail ? (e.error.detail as string) : 'Could not save the decision.'),
        ),
      )
      .subscribe((err) => {
        this.busy.set(false);
        if (err) {
          this.error.set(err);
          return;
        }
        this.saved.set('Decision recorded in the audit log.');
        this.type.set('');
        this.level.set('');
        this.reason.set('');
        this.reload.update((n) => n + 1);
        this.decided.emit();
      });
  }
}
