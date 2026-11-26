import { DatePipe } from '@angular/common';
import { Component, ElementRef, computed, inject, input, viewChild } from '@angular/core';
import { CaseAnalysis, ORIGIN_BADGE, Origin } from '../api';
import { MetaStore } from '../meta.store';
import { EVIDENCE_TYPE } from './evidence-rail';

/** "AI-drafted", "Rule-based", …: who produced the text next to it. */
@Component({
  selector: 'app-origin',
  template: `@if (badge(); as b) {<span class="origin" [class]="'origin-' + b.tone" [title]="b.title">
    @if (b.tone === 'ai') {<svg aria-hidden="true" viewBox="0 0 16 16"><path d="M8 1.5 9.6 6.4 14.5 8 9.6 9.6 8 14.5 6.4 9.6 1.5 8 6.4 6.4Z" fill="currentColor"/></svg>}
    {{ b.label }}</span>}`,
})
export class OriginBadge {
  readonly origin = input<Origin | null | undefined>();
  protected readonly badge = computed(() => {
    const o = this.origin();
    return o ? ORIGIN_BADGE[o] : null;
  });
}

const OUTCOME: Record<string, string> = {
  OK: 'Accepted after checks',
  OFFLINE: 'No model call (offline)',
  INVALID_RETRY: 'Rejected by checks, retried',
  INVALID: 'Rejected by checks again',
  FALLBACK: 'Template used instead',
};

/**
 * The AI trace drawer: for one case, what the model was given, what it produced, which checks its output had to pass,
 * and what in this demo is simulated. A modal <dialog>, so focus is trapped and Esc closes it.
 */
@Component({
  selector: 'app-ai-trace',
  imports: [DatePipe, OriginBadge],
  template: `
    <button type="button" class="btn btn-secondary btn-sm" (click)="open()" aria-haspopup="dialog">
      <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M8 1.5 9.6 6.4 14.5 8 9.6 9.6 8 14.5 6.4 9.6 1.5 8 6.4 6.4Z" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round"/></svg>
      How the AI was used
    </button>
    <dialog #drawer class="drawer" aria-labelledby="trace-h" (click)="backdrop($event)">
      <div class="drawer-head">
        <h2 id="trace-h">AI trace for {{ analysis().employee.name }}</h2>
        <button type="button" class="btn btn-quiet rail-close" (click)="close()" aria-label="Close AI trace (Esc)">
          <svg viewBox="0 0 16 16" aria-hidden="true"><path d="m4 4 8 8M12 4l-8 8" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>
        </button>
      </div>
      <div class="drawer-body">
        @if (store.meta(); as m) {
          <p class="mode-note" [class.mode-note-live]="m.aiOnline">
            <strong>{{ m.aiOnline ? 'Live · Claude (' + m.aiModel + ')' : 'Offline · fixtures' }}.</strong>
            @if (m.aiOnline) { Claude reads each email and writes the explanations; code checks every output before it is shown. }
            @else { No model was called. Extraction uses pre-computed AI output that passed the same checks; texts come from templates. {{ m.aiReason }}. }
          </p>
        }

        <section aria-labelledby="t-roles">
          <h3 id="t-roles">Who does what</h3>
          <ul class="split-list">
            <li><app-origin origin="LLM" /> Reads the evidence and extracts facts with verbatim quotes; writes the readiness rationale, conflict explanation and message drafts.</li>
            <li><app-origin origin="RULE" /> Finds gaps, resolves conflicts by source authority, sets the suggested level and its caps, assigns owners and due dates.</li>
            <li><span class="origin origin-human">Human decision</span> Only you set the official readiness. Nothing is sent or written to the tracker.</li>
          </ul>
        </section>

        <section aria-labelledby="t-input">
          <h3 id="t-input">What the model saw</h3>
          <p class="meta">One prompt (<span class="mono">extractor-v1</span>) per evidence item: its id, type, date, sender and recipient roles, title and verbatim body. Nothing else about the person is sent.</p>
          <ul class="trace-inputs">
            @for (e of inputs(); track e.id) {
              <li><span class="mono" translate="no">{{ e.id }}</span> {{ e.type }}, {{ e.date | date: 'd MMM' }}: {{ e.title }}</li>
            }
          </ul>
        </section>

        <section aria-labelledby="t-output">
          <h3 id="t-output">What it produced: {{ analysis().facts.length }} facts</h3>
          <div class="table-wrap">
            <table class="facts-table">
              <thead><tr><th scope="col">Source</th><th scope="col">Fact</th><th scope="col">Verbatim quote</th><th scope="col">Origin</th></tr></thead>
              <tbody>
                @for (f of analysis().facts; track $index) {
                  <tr>
                    <td class="mono nowrap" translate="no">{{ f.evidenceId }}</td>
                    <td>{{ f.subject }}: <strong>{{ store.level(f.value) }}</strong><span class="meta block">{{ f.factType }}, {{ store.role(f.sourceRole) }}</span></td>
                    <td class="mono quote-cell">“{{ f.quote }}”</td>
                    <td><app-origin [origin]="f.origin" /></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <ul class="split-list">
            <li><app-origin [origin]="analysis().readiness.rationaleOrigin" /> Readiness rationale</li>
            @for (c of analysis().conflicts; track c.id) { <li><app-origin [origin]="c.explanationOrigin" /> Conflict explanation: {{ c.subject }}</li> }
            @for (a of analysis().actions; track a.id) { <li><app-origin [origin]="a.draftOrigin" /> Draft to {{ a.ownerLabel }}</li> }
          </ul>
        </section>

        <section aria-labelledby="t-checks">
          <h3 id="t-checks">Checks every AI output must pass</h3>
          <ul class="checks">
            <li>Each quote is copied character for character from the evidence body, at most 25 words; anything else is rejected.</li>
            <li>Free text cites at least one evidence id, and only ids of this case.</li>
            <li>No credentials (password, token, secret, API key) and no e-mail addresses.</li>
            <li>Output must match the JSON schema; invalid output is retried once, then a template is used and marked as fallback.</li>
            <li>The model never decides: levels, gaps, conflicts and owners are rules, and the official status is your decision.</li>
          </ul>
          <h4 class="calls-h">Calls for this case ({{ analysis().traces.length }})</h4>
          <div class="table-wrap">
            <table class="calls-table">
              <thead><tr><th scope="col">Agent</th><th scope="col">Result</th><th scope="col">Prompt</th><th scope="col" class="num">Time</th><th scope="col">Detail</th></tr></thead>
              <tbody>
                @for (t of calls(); track $index) {
                  <tr><td>{{ t.agent }}</td><td>{{ t.result }}</td><td class="mono">{{ t.promptVersion }}</td>
                    <td class="num">{{ t.latencyMs }} ms</td><td>{{ t.detail }}</td></tr>
                }
              </tbody>
            </table>
          </div>
          <p class="meta">Analysed {{ analysis().analyzedAt | date: 'd MMM y, HH:mm' }} in {{ analysis().aiMode.toLowerCase() }} mode.</p>
        </section>

        <section aria-labelledby="t-sim">
          <h3 id="t-sim">What is simulated in this demo</h3>
          <ul class="checks checks-plain">
            <li>The 10 people and 8 evidence items are the fictional dataset from the brief.</li>
            <li>There is no mailbox, HR system or ticketing: drafts are copied by you, never sent.</li>
            <li>Everything is evaluated as of {{ store.meta()?.referenceDate | date: 'd MMM y' }}, the last day of the evidence.</li>
            @if (!store.meta()?.aiOnline) { <li>Offline mode replays stored AI output; with an API key the same screens show live Claude output.</li> }
          </ul>
        </section>
      </div>
    </dialog>
  `,
})
export class AiTrace {
  protected readonly store = inject(MetaStore);
  readonly analysis = input.required<CaseAnalysis>();
  private readonly drawer = viewChild.required<ElementRef<HTMLDialogElement>>('drawer');

  /** Evidence the extractor prompt was run on (tracker rows are parsed by code). */
  protected readonly inputs = computed(() =>
    this.analysis()
      .evidence.filter((e) => e.type !== 'TRACKER_ROW')
      .map((e) => ({ id: e.id, date: e.date, title: e.title, type: EVIDENCE_TYPE[e.type] ?? e.type })),
  );

  protected readonly calls = computed(() => this.analysis().traces.map((t) => ({ ...t, result: OUTCOME[t.outcome] ?? t.outcome })));

  protected open(): void {
    this.drawer().nativeElement.showModal();
  }

  protected close(): void {
    this.drawer().nativeElement.close();
  }

  /** A click on the backdrop (the dialog element itself, outside its content) closes the drawer. */
  protected backdrop(e: MouseEvent): void {
    if (e.target === this.drawer().nativeElement) {
      this.close();
    }
  }
}
