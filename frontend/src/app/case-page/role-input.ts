import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, CaseAnalysis } from '../api';
import { MetaStore, ToastStore } from '../meta.store';

/**
 * #24: what the Technical Lead and the Line Manager add to a case.
 * - Technical Lead: a technical validation (level + observed execution). It becomes evidence that the Conflict
 *   Resolver weighs highest; the PMO Coordinator still makes the official decision.
 * - Line Manager: a note on a practical blocker.
 * Shown only to those roles; the API refuses everyone else anyway.
 */
@Component({
  selector: 'app-role-input',
  imports: [FormsModule],
  template: `
    @if (store.can('validation:write')) {
      <section class="card role-input" aria-labelledby="tv-h" data-testid="tech-validation">
        <h2 id="tv-h">Technical validation</h2>
        <p class="meta">Your validation is recorded as evidence and outranks other claims on technical readiness.
          The PMO Coordinator still makes the official decision.</p>
        <form (submit)="$event.preventDefault(); validate()">
          <label for="tv-level">Level you validated</label>
          <select id="tv-level" name="level" [(ngModel)]="level" required>
            @for (l of levels; track l) { <option [value]="l">{{ store.level(l) }}</option> }
          </select>
          <label for="tv-note">What did you observe?</label>
          <textarea id="tv-note" name="note" rows="3" [(ngModel)]="note" minlength="10" required
                    placeholder="e.g. Handled both complex scenarios alone this week"></textarea>
          <button type="submit" class="btn" [disabled]="busy()">Record validation</button>
        </form>
      </section>
    }
    @if (store.can('notes:write')) {
      <section class="card role-input" aria-labelledby="lm-h" data-testid="blocker-note">
        <h2 id="lm-h">Note a practical blocker</h2>
        <form (submit)="$event.preventDefault(); addNote()">
          <label for="lm-note">What is blocking {{ employee() }}?</label>
          <textarea id="lm-note" name="text" rows="3" [(ngModel)]="text" minlength="5" required
                    placeholder="e.g. Laptop not delivered yet"></textarea>
          <button type="submit" class="btn" [disabled]="busy()">Add note</button>
        </form>
      </section>
    }
  `,
})
export class RoleInput {
  readonly caseId = input.required<string>();
  readonly employee = input<string>('');
  readonly changed = output<CaseAnalysis>();

  protected readonly store = inject(MetaStore);
  private readonly api = inject(Api);
  private readonly toasts = inject(ToastStore);

  protected readonly levels = ['SHADOWING', 'SUPPORTED_EXECUTION', 'PARTIALLY_READY', 'READY_WITH_SUPPORT', 'FINAL_READY'];
  protected level = 'READY_WITH_SUPPORT';
  protected note = '';
  protected text = '';
  protected readonly busy = signal(false);

  protected validate(): void {
    this.send(this.api.validate(this.caseId(), this.level, this.note), 'Technical validation recorded', () => (this.note = ''));
  }

  protected addNote(): void {
    this.send(this.api.addNote(this.caseId(), this.text), 'Blocker note added', () => (this.text = ''));
  }

  private send(call: ReturnType<Api['validate']>, done: string, reset: () => void): void {
    this.busy.set(true);
    call.subscribe({
      next: (a) => {
        this.busy.set(false);
        reset();
        this.toasts.show(done);
        this.changed.emit(a);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.toasts.show(e.error?.detail ?? 'Could not save');
      },
    });
  }
}
