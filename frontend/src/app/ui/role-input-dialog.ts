import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, Injector, afterNextRender, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { LucideX } from '@lucide/angular';
import { Api, RoleInput, RoleInputType } from '../api';
import { ToastStore } from '../meta.store';
import { FieldDef, ROLE_INPUT_FORMS, RoleInputContext, Values, fieldError, noteMax } from './role-input-forms';

type Step = 'edit' | 'confirm';

/**
 * The one way a stakeholder tells the PMO something (#60). A trigger button opens a native modal `<dialog>` with the
 * form for one input type; inline validation; a confirm step that says what will happen; then
 * POST /api/cases/{id}/inputs and a success toast. Escape or Cancel closes it, and focus returns to the trigger.
 *
 * `<app-role-input-dialog caseId="ONB-002" type="ACCESS_CONFIRMED" [context]="ctx" [prefill]="{ system: 'Orion Portal' }" />`
 */
@Component({
  selector: 'app-role-input-dialog',
  imports: [LucideX],
  template: `
    <button #trigger type="button" [class]="triggerClass()" [disabled]="disabled()" (click)="open()"
            [attr.aria-haspopup]="'dialog'" [attr.aria-label]="ariaLabel() || null" [attr.data-input-type]="type()">{{ label() || form().trigger }}</button>

    <dialog #dialog class="dialog" [attr.aria-labelledby]="uid + '-title'" [attr.aria-describedby]="uid + '-intro'"
            (cancel)="onCancel($event)" (close)="onClosed()">
      <form class="dialog-form" novalidate (submit)="$event.preventDefault(); step() === 'edit' ? review() : send()">
        <header class="dialog-head">
          <h2 [id]="uid + '-title'">{{ form().title(context()) }}</h2>
          <button type="button" class="icon-btn" (click)="close()" [disabled]="busy()" aria-label="Close">
            <svg lucideX [size]="18" aria-hidden="true"></svg>
          </button>
        </header>

        @if (step() === 'edit') {
          <p class="dialog-intro" [id]="uid + '-intro'">{{ form().intro }}</p>
          @for (f of form().fields; track f.key) {
            @let err = shownError(f);
            <label class="field" [for]="uid + '-' + f.key">
              <span>{{ f.label }}@if (f.required) {<span class="sr-only"> (required)</span>}</span>
              @if (f.hint) { <span class="field-hint" [id]="uid + '-' + f.key + '-hint'">{{ f.hint }}</span> }
              @switch (f.kind) {
                @case ('select') {
                  <select [id]="uid + '-' + f.key" [value]="values()[f.key] ?? ''" (change)="set(f.key, $any($event.target).value)"
                          [attr.aria-invalid]="err ? 'true' : null" [attr.aria-describedby]="describedBy(f, err)" [attr.data-field]="f.key">
                    <option value="">Choose…</option>
                    @for (c of choices(f); track c.value) { <option [value]="c.value" [selected]="values()[f.key] === c.value">{{ c.label }}</option> }
                  </select>
                }
                @case ('date') {
                  <input type="date" [id]="uid + '-' + f.key" [value]="values()[f.key] ?? ''" (input)="set(f.key, $any($event.target).value)"
                         [attr.aria-invalid]="err ? 'true' : null" [attr.aria-describedby]="describedBy(f, err)" [attr.data-field]="f.key" />
                }
                @case ('text') {
                  <input type="text" [id]="uid + '-' + f.key" [value]="values()[f.key] ?? ''" (input)="set(f.key, $any($event.target).value)"
                         autocomplete="off" [attr.aria-invalid]="err ? 'true' : null" [attr.aria-describedby]="describedBy(f, err)" [attr.data-field]="f.key" />
                }
                @default {
                  <textarea [id]="uid + '-' + f.key" rows="4" [value]="values()[f.key] ?? ''" (input)="set(f.key, $any($event.target).value)"
                            [attr.aria-invalid]="err ? 'true' : null" [attr.aria-describedby]="describedBy(f, err)" [attr.data-field]="f.key"></textarea>
                }
              }
              @if (err) { <span class="field-error" [id]="uid + '-' + f.key + '-error'">{{ err }}</span> }
            </label>
          }
          @let noteErr = shownNoteError();
          <label class="field" [for]="uid + '-note'">
            <span>{{ form().note.label }}@if (form().note.required) {<span class="sr-only"> (required)</span>}</span>
            @if (form().note.hint) { <span class="field-hint" [id]="uid + '-note-hint'">{{ form().note.hint }}</span> }
            <textarea [id]="uid + '-note'" rows="3" [value]="note()" (input)="note.set($any($event.target).value)" data-field="note"
                      [attr.aria-invalid]="noteErr ? 'true' : null"
                      [attr.aria-describedby]="join(form().note.hint ? uid + '-note-hint' : '', noteErr ? uid + '-note-error' : '')"></textarea>
            @if (noteErr) { <span class="field-error" [id]="uid + '-note-error'">{{ noteErr }}</span> }
          </label>
          <footer class="dialog-actions">
            <button type="button" class="btn btn-quiet" (click)="close()">Cancel</button>
            <button type="submit" class="btn" data-testid="input-review">Review</button>
          </footer>
        } @else {
          <h3 #confirmHeading class="dialog-confirm" tabindex="-1" [id]="uid + '-intro'">Check before you send</h3>
          <dl class="dialog-summary">
            <div><dt>Case</dt><dd>{{ context().employeeName }} · {{ caseId() }}</dd></div>
            <div><dt>You are telling the PMO</dt><dd data-testid="input-summary">{{ summary() }}</dd></div>
            @if (note().trim()) { <div><dt>Note</dt><dd class="dialog-note">{{ note().trim() }}</dd></div> }
          </dl>
          <p class="meta">This becomes evidence on the case and the case is re-analysed. The tracker is not changed; the PMO decides the official status.</p>
          @if (error(); as e) { <p class="form-error" role="alert" data-testid="input-error">{{ e }}</p> }
          <footer class="dialog-actions">
            <button type="button" class="btn btn-quiet" (click)="back()" [disabled]="busy()">Back</button>
            <button type="submit" class="btn" [disabled]="busy()" data-testid="input-send">{{ busy() ? 'Sending…' : 'Send to the PMO' }}</button>
          </footer>
        }
      </form>
    </dialog>
  `,
})
export class RoleInputDialog {
  private static next = 0;
  protected readonly uid = `rid-${++RoleInputDialog.next}`;

  private readonly api = inject(Api);
  private readonly toasts = inject(ToastStore);
  private readonly injector = inject(Injector);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');
  private readonly confirmHeading = viewChild<ElementRef<HTMLElement>>('confirmHeading');

  readonly caseId = input.required<string>();
  readonly type = input.required<RoleInputType>();
  readonly context = input.required<RoleInputContext>();
  /** Values to start with, e.g. `{ system: 'Orion Portal' }` when the trigger sits on that system's row. */
  readonly prefill = input<Values>({});
  /** Trigger text; defaults to the form's own ("I can use it", "Validate readiness"…). */
  readonly label = input<string>('');
  readonly triggerClass = input('btn btn-secondary btn-sm');
  /** Accessible name when several identical triggers share a page, e.g. "Confirm start details for Nora Venn". */
  readonly ariaLabel = input<string>('');
  readonly disabled = input(false);
  /** The stored input, after the server accepted it. Pages reload the case or wait for the live `case.updated` event. */
  readonly sent = output<RoleInput>();

  protected readonly form = computed(() => ROLE_INPUT_FORMS[this.type()]);
  protected readonly step = signal<Step>('edit');
  protected readonly values = signal<Values>({});
  protected readonly note = signal('');
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private returnTo: HTMLElement | null = null;

  private readonly errors = computed(() => {
    const out: Record<string, string> = {};
    for (const f of this.form().fields) {
      const e = fieldError(f, this.values()[f.key] ?? '', this.context());
      if (e) out[f.key] = e;
    }
    return out;
  });
  private readonly noteError = computed(() => {
    const n = this.note().trim();
    if (this.form().note.required && !n) return `Enter ${this.form().note.label.replace(/\?$/, '').toLowerCase()}.`;
    if (n.length > noteMax) return `Keep it under ${noteMax} characters (now ${n.length}).`;
    return null;
  });
  protected readonly summary = computed(() => this.form().summary(this.values(), this.context()));

  protected choices(f: FieldDef) {
    return f.choices ? f.choices(this.context()) : [];
  }

  protected shownError(f: FieldDef): string | null {
    if (f.kind === 'select' && f.required && this.choices(f).length === 0) return `There is nothing to choose for this case.`;
    return this.tried() ? (this.errors()[f.key] ?? null) : null;
  }

  protected shownNoteError(): string | null {
    return this.tried() ? this.noteError() : null;
  }

  protected describedBy(f: FieldDef, err: string | null): string | null {
    return this.join(f.hint ? `${this.uid}-${f.key}-hint` : '', err ? `${this.uid}-${f.key}-error` : '');
  }

  protected join(...ids: string[]): string | null {
    const s = ids.filter(Boolean).join(' ');
    return s || null;
  }

  protected set(key: string, value: string): void {
    this.values.update((v) => ({ ...v, [key]: value }));
  }

  /** Opens the dialog with fresh values (from the context, then `prefill`). */
  open(): void {
    const ctx = this.context();
    const initial: Values = {};
    for (const f of this.form().fields) initial[f.key] = f.initial?.(ctx) ?? '';
    this.values.set({ ...initial, ...this.prefill() });
    this.note.set('');
    this.tried.set(false);
    this.error.set(null);
    this.step.set('edit');
    this.returnTo = (document.activeElement as HTMLElement | null) ?? this.trigger().nativeElement;
    this.dialog().nativeElement.showModal();
    this.focusField();
  }

  close(): void {
    if (!this.busy()) this.dialog().nativeElement.close();
  }

  protected onCancel(e: Event): void {
    if (this.busy()) e.preventDefault(); // Escape while sending would lose the result
  }

  protected onClosed(): void {
    const target = this.returnTo?.isConnected ? this.returnTo : this.trigger().nativeElement;
    this.returnTo = null;
    target.focus();
  }

  protected review(): void {
    this.tried.set(true);
    if (Object.keys(this.errors()).length || this.noteError()) {
      this.focusField(true);
      return;
    }
    this.error.set(null);
    this.step.set('confirm');
    afterNextRender(() => this.confirmHeading()?.nativeElement.focus(), { injector: this.injector });
  }

  protected back(): void {
    this.step.set('edit');
    this.focusField();
  }

  protected send(): void {
    if (this.busy()) return;
    const form = this.form();
    this.busy.set(true);
    this.error.set(null);
    const note = this.note().trim() || null;
    this.api.submitInput(this.caseId(), { type: this.type(), payload: form.payload(this.values()), note }).subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.toasts.show(`Sent to the PMO: ${this.summary()}. It is now evidence on ${this.context().employeeName}'s case.`);
        this.sent.emit(saved);
        this.dialog().nativeElement.close();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(problemText(e));
      },
    });
  }

  /** Focuses the first invalid field, or the first field. */
  private focusField(invalidFirst = false): void {
    afterNextRender(() => {
      const root = this.dialog().nativeElement;
      const el = (invalidFirst && root.querySelector<HTMLElement>('[aria-invalid="true"]')) || root.querySelector<HTMLElement>('[data-field]');
      el?.focus();
    }, { injector: this.injector });
  }
}

/** The server's reason when it gives one (400/403 problem `detail`), otherwise what to check. */
export function problemText(e: HttpErrorResponse): string {
  if (e.error?.detail) return e.error.detail;
  if (e.status === 401) return 'Your session has expired. Sign in again, then send it again.';
  if (e.status === 403) return 'Your role cannot send this. Ask the PMO if you think it should.';
  if (e.status === 404) return "The server doesn't accept inputs yet (POST /api/cases/{id}/inputs, #60). Nothing was sent.";
  return "Couldn't send it: the server did not answer. Check your connection, then try again. Nothing was sent.";
}
