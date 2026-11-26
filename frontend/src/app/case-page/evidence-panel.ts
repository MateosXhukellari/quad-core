import { Component, HostListener, computed, inject, input, output } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, startWith, switchMap } from 'rxjs';
import { Api, EvidenceView } from '../api';

export interface EvidenceRequest {
  evidenceId: string;
  quote?: string | null;
}

type Load = { state: 'loading' } | { state: 'error' } | { state: 'ok'; view: EvidenceView };

/** Side panel showing one evidence item with the cited quote highlighted. Closes on Esc or the close button. */
@Component({
  selector: 'app-evidence-panel',
  template: `
    <aside class="evidence-panel" role="dialog" aria-modal="false" [attr.aria-label]="'Evidence ' + request().evidenceId">
      <div class="panel-head">
        <h2>Evidence {{ request().evidenceId }}</h2>
        <button type="button" class="secondary" (click)="closed.emit()" aria-label="Close evidence">✕ Close</button>
      </div>
      @switch (load().state) {
        @case ('loading') { <p class="status">Loading…</p> }
        @case ('error') { <p class="status error" role="alert">Could not load this evidence item.</p> }
        @default {
          @if (view(); as v) {
            <p class="ev-title">{{ v.title }}</p>
            <dl class="ev-meta">
              <dt>Type</dt><dd>{{ v.type }}</dd>
              <dt>Date</dt><dd>{{ v.date }}</dd>
              <dt>From → to</dt><dd>{{ v.source }}</dd>
              @if (v.inReplyTo) { <dt>In reply to</dt><dd>{{ v.inReplyTo }}</dd> }
            </dl>
            <blockquote class="ev-body" data-testid="evidence-body">{{ v.before }}@if (v.found) {<mark>{{ v.match }}</mark>}{{ v.after }}</blockquote>
            @if (v.quote && !v.found) {
              <p class="sub">The cited passage is in another evidence item; this one is shown in full.</p>
            }
          }
        }
      }
    </aside>
  `,
})
export class EvidencePanel {
  private readonly api = inject(Api);

  readonly caseId = input.required<string>();
  readonly request = input.required<EvidenceRequest>();
  readonly closed = output<void>();

  protected readonly load = toSignal(
    toObservable(computed(() => ({ caseId: this.caseId(), req: this.request() }))).pipe(
      switchMap(({ caseId, req }) =>
        this.api.evidence(caseId, req.evidenceId, req.quote).pipe(
          map((view): Load => ({ state: 'ok', view })),
          catchError(() => of<Load>({ state: 'error' })),
          startWith<Load>({ state: 'loading' }),
        ),
      ),
    ),
    { initialValue: { state: 'loading' } as Load },
  );

  protected readonly view = computed(() => {
    const l = this.load();
    return l.state === 'ok' ? l.view : null;
  });

  @HostListener('document:keydown.escape')
  protected onEscape(): void {
    this.closed.emit();
  }
}
