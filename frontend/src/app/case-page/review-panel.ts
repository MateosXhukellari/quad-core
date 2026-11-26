import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { Api, CoordinatorDecision, DecisionType, LEVEL_WORD, ReviewState } from '../api';
import { CaseStore, MetaStore, ToastStore } from '../meta.store';

const NAME_KEY = 'copilot.decidedBy';

const DECISION_LABEL: Record<DecisionType, string> = {
  ACCEPT: 'Accepted the AI suggestion',
  OVERRIDE: 'Overrode the AI suggestion',
  REQUEST_INFO: 'Requested more information',
};

/** Minimum reason length per decision; the same rules the server enforces (ReviewService). */
const MIN_REASON: Record<DecisionType, number> = { ACCEPT: 0, OVERRIDE: 10, REQUEST_INFO: 5 };

/**
 * The human checkpoint: accept the AI suggestion, override it (level and reason required) or ask for more
 * information. Checked inline, confirmed in a dialog, then recorded with the suggestion it was made against. Only this
 * changes the official status; the server re-validates and its message is shown if it disagrees.
 */
@Component({
  selector: 'app-review-panel',
  imports: [DatePipe],
  template: `
    <section id="decision" class="review" aria-labelledby="decision-h">
      <div class="review-head">
        <h2 id="decision-h">Your decision</h2>
        <p class="review-principle">The AI suggests; you decide. The tracker is never changed automatically.</p>
      </div>

      <div class="official" data-testid="official-status">
        <span class="label-sm">Official readiness</span>
        @if (state()?.official; as o) {
          <strong class="official-value">{{ store.level(o.decidedLevel) }}</strong>
          <span class="meta">{{ label[o.decisionType] }} by {{ o.decidedBy }} on {{ o.decidedAt | date: 'd MMM y, HH:mm' }}</span>
        } @else {
          <strong class="official-value">Not decided yet</strong>
          <span class="meta">The AI suggestion “{{ store.level(suggestedLevel()) }}” is not official until you decide.</span>
        }
      </div>

      <form class="decision-form" (submit)="review($event)" novalidate>
        <fieldset class="segmented">
          <legend>What do you decide about “{{ store.level(suggestedLevel()) }}”?</legend>
          @for (o of options; track o.type) {
            <label class="segment">
              <input type="radio" name="type" [value]="o.type" [checked]="type() === o.type" (change)="choose(o.type)">
              <span class="segment-title">{{ o.title }}</span>
              <span class="segment-hint">{{ o.hint }}</span>
            </label>
          }
        </fieldset>
        @if (tried() && !type()) { <p class="field-error" id="type-error">Choose Accept, Override or Request info.</p> }

        @if (type() === 'OVERRIDE') {
          <div class="field">
            <label for="override-level">New readiness level</label>
            <select #levelField id="override-level" name="level" [value]="level()" (change)="level.set($any($event.target).value)"
                    [attr.aria-invalid]="tried() && !level()" [attr.aria-describedby]="tried() && !level() ? 'level-error' : null">
              <option value="">Choose a level…</option>
              @for (l of levels(); track l.code) { <option [value]="l.code">{{ l.label }}</option> }
            </select>
            @if (tried() && !level()) { <span class="field-error" id="level-error">Choose the level you set instead.</span> }
          </div>
        }

        @if (type()) {
          <div class="field">
            <label for="reason">{{ reasonLabel() }}
              @if (!minReason()) { <span class="field-hint">(optional)</span> }</label>
            <textarea #reasonField id="reason" name="reason" rows="3" [value]="reason()" (input)="reason.set($any($event.target).value)"
                      [attr.aria-invalid]="tried() && reasonShort()" [attr.aria-describedby]="minReason() ? 'reason-count reason-error' : null"></textarea>
            <span class="field-foot">
              <span class="field-error" id="reason-error">@if (tried() && reasonShort()) {{{ reasonError() }}}</span>
              @if (minReason()) {
                <span id="reason-count" class="counter" [class.counter-ok]="!reasonShort()" aria-live="polite">{{ reasonCount() }} of at least {{ minReason() }} characters</span>
              }
            </span>
          </div>
          <div class="field field-name">
            <label for="decided-by">Your name <span class="field-hint">(recorded in the audit log)</span></label>
            <input id="decided-by" type="text" name="decidedBy" autocomplete="name" [value]="decidedBy()" (input)="decidedBy.set($any($event.target).value)">
          </div>
        }

        @if (error(); as e) { <p class="form-error" role="alert" data-testid="decision-error">{{ e }}</p> }
        <button type="submit" class="btn" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Review decision…' }}</button>
      </form>

      <dialog #confirmDialog class="dialog" aria-labelledby="confirm-h" (close)="onDialogClose()">
        <form method="dialog">
          <h2 id="confirm-h">{{ confirmTitle() }}</h2>
          <p>{{ confirmText() }}</p>
          @if (reason().trim()) { <blockquote class="dialog-quote">{{ reason().trim() }}</blockquote> }
          <p class="meta">Recorded in the audit log with the AI suggestion it was made against. The tracker is not changed.</p>
          <div class="dialog-actions">
            <button type="submit" value="cancel" class="btn btn-secondary">Go back</button>
            <button type="submit" value="confirm" class="btn">{{ confirmButton() }}</button>
          </div>
        </form>
      </dialog>

      @if (state(); as st) {
        <h3 #historyHeading class="history-h" tabindex="-1">Decision record</h3>
        @if (history().length) {
          <ol class="history-list">
            @for (h of history(); track h.id) {
              <li class="history-item" [class.is-new]="h.id === justSaved()">
                <span class="origin origin-human">Human decision</span>
                <p><strong>{{ label[h.decisionType] }}</strong>@if (h.decidedLevel) {: {{ store.level(h.decidedLevel) }}}</p>
                <p class="meta">{{ h.decidedBy }}, {{ h.decidedAt | date: 'd MMM y, HH:mm' }}. AI suggested {{ store.level(h.aiSuggestedLevel) }} ({{ h.confidenceText }}); tracker said “{{ h.trackerStatusAtDecision }}”.</p>
                @if (h.reason) { <p class="history-reason">“{{ h.reason }}”</p> }
              </li>
            }
          </ol>
        } @else {
          <p class="meta">No decision yet. Your decisions appear here and in the audit log.</p>
        }
        <details class="trace">
          <summary>Audit entries for this case ({{ st.audit.length }})</summary>
          <ul class="audit-list" data-testid="case-audit">
            @for (a of st.audit; track a.id) {
              <li><time class="meta nowrap" [attr.datetime]="a.at">{{ a.at | date: 'd MMM, HH:mm:ss' }}</time> <strong>{{ a.eventType }}</strong> by {{ a.actor }}: {{ a.details }}</li>
            } @empty { <li class="meta">Nothing recorded yet.</li> }
          </ul>
        </details>
      }
    </section>
  `,
})
export class ReviewPanel {
  private readonly api = inject(Api);
  private readonly toasts = inject(ToastStore);
  private readonly caseList = inject(CaseStore);
  protected readonly store = inject(MetaStore);

  readonly caseId = input.required<string>();
  readonly employee = input<string>('');
  readonly suggestedLevel = input.required<string>();
  /** Decisions and audit for the case, loaded by the page in parallel with the analysis. */
  readonly state = input<ReviewState | undefined>();
  /** Emitted after a decision is saved, so the page reloads the review state. */
  readonly decided = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('confirmDialog');
  private readonly levelField = viewChild<ElementRef<HTMLSelectElement>>('levelField');
  private readonly reasonField = viewChild<ElementRef<HTMLTextAreaElement>>('reasonField');
  private readonly historyHeading = viewChild<ElementRef<HTMLElement>>('historyHeading');

  protected readonly label = DECISION_LABEL;
  protected readonly options: { type: DecisionType; title: string; hint: string }[] = [
    { type: 'ACCEPT', title: 'Accept', hint: 'Make the suggestion official' },
    { type: 'OVERRIDE', title: 'Override', hint: 'Set another level, with a reason' },
    { type: 'REQUEST_INFO', title: 'Request info', hint: 'Keep the status, ask for evidence' },
  ];

  protected readonly type = signal<DecisionType | ''>('');
  protected readonly level = signal('');
  protected readonly reason = signal('');
  protected readonly decidedBy = signal(localStorage.getItem(NAME_KEY) ?? 'Coordinator');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** Set after the first "Review decision" click, so errors don't shout before the user has tried. */
  protected readonly tried = signal(false);
  protected readonly justSaved = signal<number | null>(null);

  protected readonly levels = computed(() => this.store.levels().filter((l) => l.code !== this.suggestedLevel()));
  protected readonly history = computed(() =>
    [...(this.state()?.history ?? [])]
      .sort((a, b) => b.decidedAt.localeCompare(a.decidedAt) || b.id - a.id)
      .map((h) => ({ ...h, confidenceText: `${LEVEL_WORD[h.aiConfidence].toLowerCase()} confidence` })),
  );
  protected readonly minReason = computed(() => (this.type() ? MIN_REASON[this.type() as DecisionType] : 0));
  protected readonly reasonCount = computed(() => this.reason().trim().length);
  protected readonly reasonShort = computed(() => this.reasonCount() < this.minReason());
  protected readonly reasonLabel = computed(() =>
    this.type() === 'OVERRIDE' ? 'Why do you override the suggestion?' : this.type() === 'REQUEST_INFO' ? 'What information is needed, and from whom?' : 'Note',
  );
  protected readonly reasonError = computed(() =>
    this.type() === 'OVERRIDE' ? 'Explain the override in at least 10 characters.' : 'Say what is needed and from whom (at least 5 characters).',
  );

  protected readonly confirmTitle = computed(() => {
    const who = this.employee() || 'this person';
    switch (this.type()) {
      case 'OVERRIDE': return `Override readiness for ${who}?`;
      case 'REQUEST_INFO': return `Request more information for ${who}?`;
      default: return `Accept the suggestion for ${who}?`;
    }
  });
  protected readonly confirmText = computed(() => {
    const suggested = this.store.level(this.suggestedLevel());
    switch (this.type()) {
      case 'OVERRIDE': return `The official readiness becomes ${this.store.level(this.level())} instead of the AI suggestion ${suggested}.`;
      case 'REQUEST_INFO': return 'The official readiness stays as it is. Your request is recorded for follow-up.';
      default: return `The official readiness becomes ${suggested}.`;
    }
  });
  protected readonly confirmButton = computed(() =>
    this.type() === 'OVERRIDE' ? 'Override readiness' : this.type() === 'REQUEST_INFO' ? 'Record request' : 'Accept suggestion',
  );

  protected choose(t: DecisionType): void {
    this.type.set(t);
    this.error.set(null);
  }

  /** Check inline first; only a valid decision opens the confirmation dialog. */
  protected review(event: Event): void {
    event.preventDefault();
    this.tried.set(true);
    this.error.set(null);
    const t = this.type();
    if (!t) {
      return;
    }
    if (t === 'OVERRIDE' && !this.level()) {
      this.levelField()?.nativeElement.focus();
      return;
    }
    if (this.reasonShort()) {
      this.reasonField()?.nativeElement.focus();
      return;
    }
    const dialog = this.dialog().nativeElement;
    dialog.returnValue = ''; // Esc keeps the previous returnValue; never let it re-confirm an old decision
    dialog.showModal();
  }

  protected onDialogClose(): void {
    if (this.dialog().nativeElement.returnValue === 'confirm') {
      this.save();
    }
  }

  private save(): void {
    const type = this.type();
    if (!type) {
      return;
    }
    this.busy.set(true);
    localStorage.setItem(NAME_KEY, this.decidedBy());
    this.api
      .decide(this.caseId(), {
        type,
        overrideLevel: type === 'OVERRIDE' ? this.level() || null : null,
        reason: this.reason(),
        decidedBy: this.decidedBy(),
      })
      .subscribe({
        next: (d: CoordinatorDecision) => {
          this.busy.set(false);
          this.justSaved.set(d.id);
          this.toasts.show(
            d.decidedLevel
              ? `Decision recorded. Official readiness is now ${this.store.level(d.decidedLevel)}.`
              : 'Request recorded. The official readiness is unchanged.',
          );
          this.type.set('');
          this.level.set('');
          this.reason.set('');
          this.tried.set(false);
          this.decided.emit();
          this.caseList.cases.reload(); // dashboard row and attention bell show the new official level
          this.historyHeading()?.nativeElement.focus(); // the save button was disabled; land next to the new entry
        },
        error: (e: HttpErrorResponse) => {
          this.busy.set(false);
          this.error.set(
            e.status === 400 && e.error?.detail
              ? e.error.detail
              : "Can't save the decision: the server on :8080 did not answer. Check that the backend is running, then try again.",
          );
        },
      });
  }
}
