import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, signal, viewChild } from '@angular/core';
import { LucideChevronLeft, LucideChevronRight, LucideX } from '@lucide/angular';
import { CaseSummary, LEVEL_WORD, NextAction } from '../../api';
import { MetaStore } from '../../meta.store';
import { ReadinessStepper } from '../../dashboard/readiness-stepper';

export interface AgendaItem {
  c: CaseSummary;
  kind: 'high' | 'decide' | 'stale';
  why: string;
  next: NextAction | null;
  done: number;
  days: number;
}

/**
 * Present mode (#66): one agenda case per screen in large type for a projector (1280×720). A modal <dialog> traps focus;
 * ←/→ step through the agenda, Esc exits (also leaving browser full screen) and focus returns to the trigger.
 */
@Component({
  selector: 'app-present',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReadinessStepper, LucideChevronLeft, LucideChevronRight, LucideX],
  host: { '(document:fullscreenchange)': 'onFullscreen()' },
  template: `
    <dialog #dlg class="present" aria-labelledby="present-h" (keydown)="onKey($event)" (close)="closed()">
      @if (item(); as a) {
        <div class="p-top">
          <span class="p-count" aria-live="polite">Agenda item {{ i() + 1 }} of {{ items().length }}</span>
          <button type="button" class="p-btn" (click)="dlg.close()" aria-label="Exit present mode (Esc)"><svg lucideX [size]="28"></svg></button>
        </div>
        <div class="p-body">
          <p class="p-kind"><span class="badge" [class]="'badge sev-' + a.c.risk">{{ word[a.c.risk] }} risk</span>
            <span class="p-meta">{{ a.c.caseId }}, {{ a.c.project ?? 'no project' }}, {{ a.c.movement }}, day {{ a.days }} since start</span></p>
          <h2 id="present-h" class="p-name">{{ a.c.employee }}</h2>
          <p class="p-why">{{ a.why }}</p>
          <app-readiness-stepper class="p-stepper" [level]="a.c.suggestedLevel" [official]="a.c.officialLevel" />
          <dl class="p-facts">
            <div><dt>Checklist</dt><dd>{{ a.c.checklistConfirmed }} of {{ a.c.checklistTotal }} confirmed</dd></div>
            <div><dt>Tracker says</dt><dd>{{ a.c.trackerStatus }}</dd></div>
            <div><dt>Decision</dt><dd>{{ a.c.officialLevel ? store.level(a.c.officialLevel) : 'Not decided yet' }}</dd></div>
          </dl>
          @if (a.next; as n) {
            <div class="p-next">
              <p class="p-label">Next action for {{ n.ownerLabel }}{{ n.ownerName ? ' (' + n.ownerName + ')' : '' }}, due {{ n.dueDate | date: 'd MMM' }}</p>
              <p class="p-action">{{ n.action }}</p>
            </div>
          }
        </div>
        <div class="p-nav">
          <button type="button" class="p-btn" (click)="go(-1)" [disabled]="i() === 0" aria-label="Previous agenda item (Left arrow)"><svg lucideChevronLeft [size]="32"></svg></button>
          <span class="p-hint">Left and right arrows to move, Esc to exit</span>
          <button type="button" class="p-btn" (click)="go(1)" [disabled]="i() === items().length - 1" aria-label="Next agenda item (Right arrow)"><svg lucideChevronRight [size]="32"></svg></button>
        </div>
      }
    </dialog>
  `,
  styles: `
    .present { width: 100vw; height: 100vh; max-width: none; max-height: none; margin: 0; padding: clamp(16px, 3vw, 40px); border: 0;
      background: var(--surface); color: var(--ink-900); flex-direction: column; overscroll-behavior: contain; }
    .present[open] { display: flex; }
    .present::backdrop { background: var(--canvas); }
    .p-top, .p-nav { display: flex; align-items: center; justify-content: space-between; gap: var(--s-4); }
    .p-count, .p-hint { color: var(--ink-600); font-size: var(--t-lg); font-variant-numeric: tabular-nums; }
    .p-body { flex: 1; display: flex; flex-direction: column; justify-content: safe center; gap: var(--s-3); padding: var(--s-3) 0; max-width: 1100px; }
    .p-kind { display: flex; flex-wrap: wrap; align-items: center; gap: var(--s-3); font-size: var(--t-lg); }
    .p-kind .badge { font-size: var(--t-md); }
    .p-meta { color: var(--ink-600); }
    .p-name { font-family: var(--font-display); font-size: clamp(2rem, 4.5vw, 3.25rem); font-weight: 700; line-height: 1.05; }
    .p-why { font-size: clamp(1.25rem, 2.2vw, 1.75rem); line-height: 1.35; max-width: 50ch; }
    .p-stepper { zoom: 1.3; width: fit-content; }
    .p-facts { display: flex; flex-wrap: wrap; gap: var(--s-2) var(--s-7); margin: 0; font-size: var(--t-lg); }
    .p-facts dt { color: var(--ink-600); font-size: var(--t-md); }
    .p-facts dd { margin: 0; font-weight: 600; }
    .p-next { padding: var(--s-4) var(--s-5); border-left: 4px solid var(--accent); background: var(--accent-50); border-radius: var(--radius-sm); max-width: 60rem; }
    .p-label { color: var(--accent-700); font-weight: 600; }
    .p-action { font-size: clamp(1.125rem, 2vw, 1.5rem); line-height: 1.4; margin-top: var(--s-1); }
    .p-btn { display: grid; place-items: center; width: 56px; height: 56px; border-radius: var(--radius); border: 1px solid var(--line-strong);
      background: var(--surface); color: var(--ink-900); cursor: pointer; }
    .p-btn:hover { background: var(--accent-50); border-color: var(--accent); color: var(--accent-700); }
    .p-btn:active { transform: translateY(1px); }
    .p-btn:disabled { color: var(--ink-500); opacity: .6; border-color: var(--line); background: var(--surface); cursor: not-allowed; }
  `,
})
export class Present {
  protected readonly store = inject(MetaStore);
  readonly items = input.required<AgendaItem[]>();
  protected readonly i = signal(0);
  protected readonly item = computed(() => this.items()[Math.min(this.i(), this.items().length - 1)] ?? null);
  protected readonly word = LEVEL_WORD;
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');
  private trigger: HTMLElement | null = null;

  open(i: number): void {
    if (!this.items().length) return;
    this.trigger = document.activeElement as HTMLElement | null;
    this.i.set(i);
    const d = this.dlg().nativeElement;
    d.showModal();
    // Full screen is a bonus: if the browser refuses, the dialog still fills the window.
    d.requestFullscreen?.().catch(() => undefined);
  }

  protected go(step: number): void {
    this.i.update((i) => Math.max(0, Math.min(this.items().length - 1, i + step)));
  }

  protected onKey(e: KeyboardEvent): void {
    if (e.key === 'ArrowRight' || e.key === 'PageDown') { e.preventDefault(); this.go(1); }
    else if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); this.go(-1); }
  }

  /** Esc in full screen only leaves full screen; close the dialog with it so one Esc always exits. */
  protected onFullscreen(): void {
    const d = this.dlg().nativeElement;
    if (!document.fullscreenElement && d.open) d.close();
  }

  protected closed(): void {
    if (document.fullscreenElement) void document.exitFullscreen();
    this.trigger?.focus();
  }
}
