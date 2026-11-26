import { DatePipe } from '@angular/common';
import { Component, ElementRef, afterRenderEffect, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { LucideMail, LucideTable2, LucideX } from '@lucide/angular';
import { Api } from '../api';
import { MetaStore } from '../meta.store';
import { EVIDENCE_TYPE, EvChip, EvidenceRail } from './evidence-rail';

/**
 * The evidence rail: the original source of a citation, its cited quote highlighted and scrolled into view. A docked
 * right-hand panel on wide screens, a bottom sheet on narrow ones. Esc or Close returns focus to the citation chip.
 */
@Component({
  selector: 'app-evidence-panel',
  imports: [DatePipe, EvChip, LucideMail, LucideTable2, LucideX],
  host: { '(document:keydown.escape)': 'onEscape()' },
  template: `
    <aside id="evidence-rail" class="rail" aria-labelledby="rail-title">
      <header class="rail-head">
        <span class="rail-icon" aria-hidden="true">
          @switch (type()) {
            @case ('EMAIL') {
              <svg lucideMail [size]="20"></svg>
            }
            @default {
              <svg lucideTable2 [size]="20"></svg>
            }
          }
        </span>
        <h2 id="rail-title" tabindex="-1">
          <span class="rail-kind">{{ typeLabel() }}</span>
          <span class="mono" translate="no">{{ request().evidenceId }}</span>
        </h2>
        <button type="button" class="btn btn-quiet rail-close" (click)="rail.close()" aria-label="Close evidence (Esc)">
          <svg lucideX [size]="18"></svg>
        </button>
      </header>

      <div class="rail-body">
        @if (evidence.error()) {
          <div class="state state-error" role="alert">
            <p>Can't load {{ request().evidenceId }}. Can't reach the server on :8080. Is the backend running?</p>
            <button type="button" class="btn btn-secondary" (click)="evidence.reload()">Retry</button>
          </div>
        } @else if (evidence.hasValue()) {
          @let v = evidence.value();
          <p class="rail-title">{{ v.title }}</p>
          <dl class="rail-meta">
            <div><dt>From</dt><dd>{{ v.source }}</dd></div>
            <div><dt>Date</dt><dd><time [attr.datetime]="v.date">{{ v.date | date: 'EEE d MMM y' }}</time></dd></div>
            @if (v.inReplyTo) { <div><dt>In reply to</dt><dd><app-ev [id]="v.inReplyTo" /></dd></div> }
          </dl>
          @if (v.quote) {
            <p class="rail-status" [class.rail-status-miss]="!v.found">
              @if (v.found) { The cited passage is highlighted. } @else { The cited passage is in another evidence item; this one is shown in full. }
            </p>
          }
          <blockquote class="rail-source" data-testid="evidence-body">{{ v.before }}@if (v.found) {<mark>{{ v.match }}</mark>}{{ v.after }}</blockquote>
          <p class="meta">Verbatim from the source file. The copilot never edits evidence.</p>
        } @else {
          <span class="skeleton skeleton-line" style="width: 70%"></span>
          <span class="skeleton skeleton-line" style="width: 45%"></span>
          <span class="skeleton skeleton-block"></span>
        }
      </div>
    </aside>
  `,
})
export class EvidencePanel {
  private readonly api = inject(Api);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly rail = inject(EvidenceRail);
  protected readonly store = inject(MetaStore);

  readonly caseId = input.required<string>();
  readonly request = input.required<{ evidenceId: string; quote?: string | null }>();

  protected readonly evidence = rxResource({
    params: () => ({ caseId: this.caseId(), req: this.request() }),
    stream: ({ params }) => this.api.evidence(params.caseId, params.req.evidenceId, params.req.quote),
  });

  protected readonly type = computed(() => (this.evidence.hasValue() ? this.evidence.value().type : 'EMAIL'));
  protected readonly typeLabel = computed(() => (this.evidence.hasValue() ? EVIDENCE_TYPE[this.type()] ?? 'Evidence' : 'Evidence'));

  constructor() {
    // Focus the rail when it opens (keyboard users land in it); scroll the highlight into view once loaded.
    let focused = false;
    afterRenderEffect(() => {
      const loaded = this.evidence.hasValue() ? this.evidence.value() : null;
      const el = this.host.nativeElement;
      if (!focused) {
        focused = true;
        el.querySelector<HTMLElement>('#rail-title')?.focus({ preventScroll: true });
      }
      if (loaded?.found) {
        const smooth = !matchMedia('(prefers-reduced-motion: reduce)').matches;
        el.querySelector('mark')?.scrollIntoView({ block: 'center', behavior: smooth ? 'smooth' : 'auto' });
      }
    });
  }

  /** Esc closes the rail, unless a dialog or popover is open (they handle their own Esc). */
  protected onEscape(): void {
    if (!document.querySelector('dialog[open], :popover-open')) {
      this.rail.close();
    }
  }
}
