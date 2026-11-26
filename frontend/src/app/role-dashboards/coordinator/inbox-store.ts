import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Api, RoleInput } from '../../api';
import { MetaStore, ToastStore } from '../../meta.store';
import { LiveEvents } from '../live';

const SEEN_KEY = 'copilot.inbox.seen';

const VERB: Record<string, string> = {
  READINESS_VALIDATED: 'validated readiness', KT_PLAN: 'defined a KT plan', ACCESS_CONFIRMED: 'confirmed access',
  QUESTION: 'asked a question', BLOCKER_RESOLVED: 'marked a blocker as resolved', ROLE_CONFIRMED: 'confirmed project and role',
  START_CONFIRMED: 'confirmed the start', INFO_MISSING: 'flagged missing information',
  BLOCKER_NOTE: 'added a note on a practical blocker', TECH_VALIDATION: 'validated readiness',
};

/**
 * "validated readiness as Final Ready": what a role input changed, in the coordinator's words (#60 types). Live events
 * carry no payload, so without one it falls back to the verb alone.
 */
export function describeInput(i: { type: string; payload?: Record<string, unknown> }, level: (code: string) => string): string {
  const p = i.payload as Record<string, string & string[]> | undefined;
  if (!p) return VERB[i.type] ?? `sent an input (${i.type})`;
  switch (i.type) {
    case 'READINESS_VALIDATED': return `validated readiness as ${level(p['level'])}`;
    case 'KT_PLAN': return `defined a KT plan (${p['topics']?.length ?? 0} topics)`;
    case 'ACCESS_CONFIRMED': return `confirmed access to ${p['system']}`;
    case 'QUESTION': return `asked: “${p['text']}”`;
    case 'BLOCKER_RESOLVED': return 'marked a blocker as resolved';
    case 'ROLE_CONFIRMED': return `confirmed project ${p['project']} and role ${p['role']}`;
    case 'START_CONFIRMED': return `confirmed the start date ${p['startDate']} (${p['movement']})`;
    case 'INFO_MISSING': return `flagged missing information: ${p['field']}`;
    default: return `sent an input (${i.type})`;
  }
}

/**
 * The PMO inbox (#65): open stakeholder inputs from GET /api/inputs?open=true (#60), kept live by #61. Shared by the
 * coordinator desk and the top-bar bell; only loaded for the PMO coordinator (everyone else would get 403).
 */
@Injectable({ providedIn: 'root' })
export class InboxStore {
  private readonly api = inject(Api);
  private readonly meta = inject(MetaStore);
  private readonly toasts = inject(ToastStore);
  readonly enabled = computed(() => this.meta.me()?.roles.includes('PMO_COORDINATOR') ?? false);
  readonly inputs = rxResource({ params: () => this.enabled() || undefined, stream: () => this.api.inputs(true) });
  readonly list = computed(() => (this.inputs.hasValue() ? this.inputs.value() : []));
  /** When the coordinator last opened the inbox (ISO); inputs after it count as new. */
  readonly lastSeen = signal(localStorage.getItem(SEEN_KEY) ?? '');
  readonly fresh = computed(() => this.list().filter((i) => i.createdAt > this.lastSeen()));
  readonly acking = signal<number | null>(null);

  constructor() {
    const live = inject(LiveEvents);
    live.on('input.created', 'open').subscribe(() => this.enabled() && this.inputs.reload());
    live.on('input.acknowledged').subscribe(({ data }) => this.drop(data.inputId));
  }

  markSeen(): void {
    const now = new Date().toISOString();
    localStorage.setItem(SEEN_KEY, now);
    this.lastSeen.set(now);
  }

  /** `done` lets a page animate the row out first; it is told whether the server accepted. */
  acknowledge(i: RoleInput, who: string, done?: (ok: boolean) => void): void {
    this.acking.set(i.id);
    this.api.acknowledge(i.id).subscribe({
      next: () => {
        this.acking.set(null);
        this.drop(i.id);
        done?.(true);
        this.toasts.show(`Acknowledged ${who}'s input. It is still evidence on the case.`);
      },
      error: (e: HttpErrorResponse) => {
        this.acking.set(null);
        done?.(false);
        this.toasts.show(e.status === 0 || e.status >= 500 ? "Can't acknowledge: the server did not answer. Is the backend running?" : `Can't acknowledge this input (error ${e.status}).`, 'error');
      },
    });
  }

  private drop(id: number): void {
    if (this.inputs.hasValue()) this.inputs.set(this.inputs.value().filter((x) => x.id !== id));
  }
}
