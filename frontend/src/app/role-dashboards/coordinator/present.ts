import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { LucideArrowLeft, LucideArrowRight, LucideX } from '@lucide/angular';
import { Api, CaseSummary, CoordinatorDecision, LEVEL_WORD, NextAction } from '../../api';
import { MetaStore, ToastStore, headline } from '../../meta.store';
import { ReadinessStepper } from '../../dashboard/readiness-stepper';

export interface AgendaItem {
  c: CaseSummary;
  kind: 'high' | 'decide' | 'stale';
  why: string;
  next: NextAction | null;
  done: number;
  days: number;
}

/** One action assigned in the meeting (#100 Part 4); recorded for the minutes until Nudge (#97) can send it. */
export interface AssignedAction { caseId: string; employee: string; owner: string; what: string; due: string }

/**
 * Meeting flow (#100 Part 4, on #66's present mode): one agenda case per screen in large type for a projector (1280×720). A modal <dialog> traps focus;
 * ←/→ step through the agenda, D decides (a real POST /decisions), A assigns an action, S skips, Esc ends the meeting
 * (also leaving browser full screen) and focus returns to the trigger. The agenda is frozen when the meeting starts.
 */
@Component({
  selector: 'app-present',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReadinessStepper, LucideArrowLeft, LucideArrowRight, LucideX],
  host: { '(document:fullscreenchange)': 'onFullscreen()' },
  template: `
    <dialog #dlg class="present" tabindex="-1" [attr.aria-labelledby]="item() ? 'present-h' : null" [attr.aria-label]="item() ? null : 'Status meeting'" (keydown)="onKey($event)" (cancel)="onCancel($event)" (close)="closed()">
      @if (item(); as a) {
        <div class="p-top">
          <span class="p-count" aria-live="polite">Agenda item {{ i() + 1 }} of {{ items().length }}</span>
          <button type="button" class="p-btn" (click)="dlg.close()" aria-label="End the meeting (Esc)"><svg lucideX [size]="28"></svg></button>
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
              <p class="p-action" [title]="n.action">{{ short(n.action) }}</p>
            </div>
          }
          <div class="p-flow">
            @switch (mode()) {
              @case ('decide') {
                <form class="p-form" (submit)="$event.preventDefault(); decide(a)">
                  <label>Level <select name="level" (change)="level.set($any($event.target).value)">
                    @for (l of store.levels(); track l.code) { <option [value]="l.code" [selected]="l.code === a.c.suggestedLevel">{{ l.label }}{{ l.code === a.c.suggestedLevel ? ' (AI)' : '' }}</option> }
                  </select></label>
                  <label class="grow">Reason{{ level() !== a.c.suggestedLevel ? ' (required, 10+ characters)' : ' (optional)' }}
                    <input name="reason" autocomplete="off" [value]="reason()" (input)="reason.set($any($event.target).value)"></label>
                  <button type="submit" class="btn" [disabled]="busy()">{{ busy() ? 'Saving…' : level() === a.c.suggestedLevel ? 'Accept' : 'Override' }}</button>
                  <button type="button" class="btn btn-quiet" (click)="mode.set(null)">Cancel</button>
                  @if (error()) { <p class="field-error grow" role="alert">{{ error() }}</p> }
                </form>
              }
              @case ('assign') {
                <form class="p-form" (submit)="$event.preventDefault(); assign(a)">
                  <label>Owner <input name="owner" autocomplete="off" [value]="owner()" (input)="owner.set($any($event.target).value)"></label>
                  <label class="grow">What <input name="what" autocomplete="off" [value]="what()" (input)="what.set($any($event.target).value)"></label>
                  <label>Due <input name="due" type="date" [value]="due()" (input)="due.set($any($event.target).value)"></label>
                  <button type="submit" class="btn">Assign</button>
                  <button type="button" class="btn btn-quiet" (click)="mode.set(null)">Cancel</button>
                  @if (error()) { <p class="field-error grow" role="alert">{{ error() }}</p> }
                </form>
              }
              @default {
                <button type="button" class="btn" (click)="start('decide', a)" aria-keyshortcuts="d">Decide <kbd>D</kbd></button>
                <button type="button" class="btn btn-secondary" (click)="start('assign', a)" aria-keyshortcuts="a">Assign <kbd>A</kbd></button>
                <button type="button" class="btn btn-quiet" (click)="skip()" aria-keyshortcuts="s">Skip <kbd>S</kbd></button>
                @if (done().has(a.c.caseId)) { <span class="tag tag-accent">{{ done().get(a.c.caseId) }}</span> }
              }
            }
          </div>
        </div>
        <div class="p-nav">
          <button type="button" class="p-btn" (click)="go(-1)" [disabled]="i() === 0" aria-label="Previous agenda item (Left arrow)"><svg lucideArrowLeft [size]="32"></svg></button>
          <span class="p-hint">←/→ move · D decide · A assign · S skip · Esc ends the meeting</span>
          <button type="button" class="p-btn" (click)="go(1)" [disabled]="i() === items().length - 1" aria-label="Next agenda item (Right arrow)"><svg lucideArrowRight [size]="32"></svg></button>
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
    .p-flow { display: flex; flex-wrap: wrap; align-items: center; gap: var(--s-2) var(--s-3); min-height: 56px; }
    .p-flow kbd { font-family: var(--font-mono); font-size: var(--t-xs); padding: 0 4px; border: 1px solid currentColor; border-radius: 4px; margin-left: 4px; opacity: .8; }
    .p-form { display: flex; flex-wrap: wrap; align-items: end; gap: var(--s-2) var(--s-3); width: 100%; max-width: 60rem; }
    .p-form label { display: flex; flex-direction: column; gap: 2px; font-size: var(--t-sm); color: var(--ink-600); }
    .p-form .grow { flex: 1 1 16rem; }
    .p-form input, .p-form select { min-height: 44px; padding: 0 var(--s-3); border: 1px solid var(--line-strong); border-radius: var(--radius-sm); background: var(--surface); color: var(--ink-900); font-size: var(--t-md); }
    .p-btn { display: grid; place-items: center; width: 56px; height: 56px; border-radius: var(--radius); border: 1px solid var(--line-strong);
      background: var(--surface); color: var(--ink-900); cursor: pointer; }
    .p-btn:hover { background: var(--accent-50); border-color: var(--accent); color: var(--accent-700); }
    .p-btn:active { transform: translateY(1px); }
    .p-btn:disabled { color: var(--ink-500); opacity: .6; border-color: var(--line); background: var(--surface); cursor: not-allowed; }
  `,
})
export class Present {
  protected readonly store = inject(MetaStore);
  private readonly api = inject(Api);
  private readonly toasts = inject(ToastStore);
  readonly items = input.required<AgendaItem[]>();
  readonly decided = output<{ item: AgendaItem; decision: CoordinatorDecision }>();
  readonly assigned = output<AssignedAction>();
  readonly ended = output<void>();
  /** The agenda as it was when the meeting started: decisions don't reshuffle it mid-meeting. */
  private readonly frozen = signal<AgendaItem[]>([]);
  protected readonly i = signal(0);
  protected readonly item = computed(() => this.frozen()[Math.min(this.i(), this.frozen().length - 1)] ?? null);
  protected readonly mode = signal<'decide' | 'assign' | null>(null);
  protected readonly level = signal('');
  protected readonly reason = signal('');
  protected readonly owner = signal('');
  protected readonly what = signal('');
  protected readonly due = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** What happened per case in this meeting ("Accepted", "Skipped", "2 actions"), shown as a tag. */
  protected readonly done = signal(new Map<string, string>());
  protected readonly short = headline;
  protected readonly word = LEVEL_WORD;
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');
  private trigger: HTMLElement | null = null;

  open(i: number): void {
    if (!this.items().length) return;
    this.frozen.set(this.items());
    this.mode.set(null);
    this.trigger = document.activeElement as HTMLElement | null;
    this.i.set(i);
    const d = this.dlg().nativeElement;
    d.showModal();
    // Full screen is a bonus: if the browser refuses, the dialog still fills the window.
    d.requestFullscreen?.().catch(() => undefined);
  }

  protected go(step: number): void {
    this.mode.set(null);
    this.i.update((i) => Math.max(0, Math.min(this.frozen().length - 1, i + step)));
  }

  protected onKey(e: KeyboardEvent): void {
    const a = this.item();
    if (this.mode() || !a || e.ctrlKey || e.metaKey || e.altKey || (e.target as HTMLElement).closest('input, select, textarea')) return;
    const k = e.key.toLowerCase();
    if (e.key === 'ArrowRight' || e.key === 'PageDown') { e.preventDefault(); this.go(1); }
    else if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); this.go(-1); }
    else if (k === 'd' || k === 'a') { e.preventDefault(); this.start(k === 'd' ? 'decide' : 'assign', a); }
    else if (k === 's') { e.preventDefault(); this.skip(); }
  }

  protected start(mode: 'decide' | 'assign', a: AgendaItem): void {
    this.error.set(null);
    this.level.set(a.c.suggestedLevel);
    this.reason.set('');
    this.owner.set(a.next ? (a.next.ownerName ?? a.next.ownerLabel) : '');
    this.what.set(a.next ? headline(a.next.action) : '');
    this.due.set(a.next?.dueDate ?? this.store.meta()?.referenceDate ?? '');
    this.mode.set(mode);
    // focus the first field of the form once it renders
    setTimeout(() => this.dlg().nativeElement.querySelector<HTMLElement>('.p-form input, .p-form select')?.focus());
  }

  protected skip(): void {
    const a = this.item();
    if (a && !this.done().has(a.c.caseId)) this.mark(a, 'Skipped');
    if (this.i() === this.frozen().length - 1) this.dlg().nativeElement.close();
    else this.go(1);
  }

  protected decide(a: AgendaItem): void {
    const override = this.level() !== a.c.suggestedLevel;
    const reason = this.reason().trim();
    if (override && reason.length < 10) return this.error.set('Override needs a reason of at least 10 characters.');
    this.busy.set(true);
    this.api.decide(a.c.caseId, {
      type: override ? 'OVERRIDE' : 'ACCEPT', overrideLevel: override ? this.level() : null, reason,
      decidedBy: this.store.me()?.displayName ?? 'Coordinator',
    }).subscribe({
      next: (decision) => {
        this.busy.set(false);
        this.mark(a, override ? `Overridden: ${this.store.level(this.level())}` : 'Accepted');
        this.toasts.show(`${a.c.employee}: ${override ? 'overridden to' : 'accepted'} ${this.store.level(decision.decidedLevel)}.`);
        this.decided.emit({ item: a, decision });
        this.mode.set(null);
        this.dlg().nativeElement.focus();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.status === 0 || e.status >= 500 ? "Can't record the decision: the server on :8080 did not answer. Is the backend running?" : (e.error?.detail ?? `Can't record the decision (error ${e.status}).`));
      },
    });
  }

  protected assign(a: AgendaItem): void {
    if (!this.owner().trim() || !this.what().trim()) return this.error.set('Say who owns the action and what they should do.');
    this.assigned.emit({ caseId: a.c.caseId, employee: a.c.employee, owner: this.owner().trim(), what: this.what().trim(), due: this.due() });
    const n = (parseInt(this.done().get(a.c.caseId) ?? '', 10) || 0) + 1;
    this.mark(a, `${n} ${n === 1 ? 'action' : 'actions'} assigned`);
    this.toasts.show(`Assigned to ${this.owner().trim()}: ${this.what().trim()}. It goes into the minutes.`);
    this.mode.set(null);
    this.dlg().nativeElement.focus();
  }

  private mark(a: AgendaItem, text: string): void {
    this.done.update((m) => new Map(m).set(a.c.caseId, text));
  }

  /** Esc in full screen only leaves full screen; close the dialog with it so one Esc always exits. */
  protected onFullscreen(): void {
    const d = this.dlg().nativeElement;
    if (document.fullscreenElement || !d.open) return;
    if (this.mode()) this.mode.set(null); // the Esc was meant for the form
    else d.close();
  }

  /** Esc inside a form cancels the form; otherwise it ends the meeting. */
  protected onCancel(e: Event): void {
    if (this.mode()) {
      e.preventDefault();
      this.mode.set(null);
      this.dlg().nativeElement.focus();
    }
  }

  protected closed(): void {
    if (document.fullscreenElement) void document.exitFullscreen();
    this.trigger?.focus();
    this.ended.emit();
  }
}
