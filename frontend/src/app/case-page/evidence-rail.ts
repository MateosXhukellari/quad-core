import { Component, Injectable, computed, inject, input, signal } from '@angular/core';
import { CitePipe } from './cite.pipe';

/** Evidence type (domain EvidenceType) in plain words. */
export const EVIDENCE_TYPE: Record<string, string> = {
  EMAIL: 'Email',
  UPDATE: 'Status update',
  TRACKER_NOTE: 'Tracker note',
  TRACKER_ROW: 'Tracker row',
};

export interface EvidenceRequest {
  evidenceId: string;
  quote?: string | null;
}

/**
 * Which evidence the rail shows. Provided by the case page, so every section (findings, ladder, conflicts, timeline)
 * can open a citation without passing events up. Closing returns focus to the chip that opened it.
 */
@Injectable()
export class EvidenceRail {
  readonly selected = signal<EvidenceRequest | null>(null);
  private trigger: HTMLElement | null = null;

  open(evidenceId: string, quote?: string | null, trigger?: EventTarget | null): void {
    // Keep the original opener while hopping between citations inside the rail.
    if (!this.selected() || !(trigger instanceof HTMLElement && trigger.closest('.rail'))) {
      this.trigger = trigger instanceof HTMLElement ? trigger : null;
    }
    this.selected.set({ evidenceId, quote });
  }

  close(): void {
    this.selected.set(null);
    const t = this.trigger;
    this.trigger = null;
    if (t?.isConnected) {
      t.focus();
    }
  }
}

/** A citation chip such as EV-02: opens the evidence rail at the cited quote. */
@Component({
  selector: 'app-ev',
  template: `<button type="button" class="ev-chip" translate="no" aria-controls="evidence-rail"
    [attr.aria-expanded]="open()" [attr.aria-label]="'Show evidence ' + id()"
    (click)="rail.open(id(), quote(), $event.currentTarget)">{{ id() }}</button>`,
})
export class EvChip {
  protected readonly rail = inject(EvidenceRail);
  readonly id = input.required<string>();
  readonly quote = input<string | null>();
  protected readonly open = computed(() => this.rail.selected()?.evidenceId === this.id());
}

/** Text with inline [EV-xx] citations rendered as chips. */
@Component({
  selector: 'app-cited',
  imports: [CitePipe, EvChip],
  template: `@for (seg of text() | cite; track $index) {@if (seg.ref) {<app-ev [id]="seg.ref" />} @else {{{ seg.text }}}}`,
})
export class CitedText {
  readonly text = input<string | null>();
}
