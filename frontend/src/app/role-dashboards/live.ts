import { ChangeDetectionStrategy, Component, DestroyRef, Injectable, computed, inject, input, signal } from '@angular/core';
import { Observable, Subject, filter } from 'rxjs';

/*
 * shortcut: interim reader for GET /api/events (#61) until Ledio's LiveEvents + LiveBadge (#85, ui/ and session.ts) land
 * on main; same public API (status, lastEventAt, on), so swapping is an import change. Delete this file then.
 */

/** Event names and payloads from the #61 contract. */
export interface LiveEventMap {
  'case.updated': { caseId: string; risk: string; suggestedLevel: string; reason: string; at: string };
  'input.created': { inputId: number; caseId: string; role: string; type: string; authorName: string; at: string };
  'input.acknowledged': { inputId: number; caseId: string; acknowledgedBy: string; at: string };
  'decision.recorded': { caseId: string; type: string; decidedLevel: string | null; decidedBy: string; at: string };
  /** Emitted locally on every (re)connect: there is no replay, so pages re-fetch what they show. */
  open: Record<string, never>;
}
export type LiveEventType = keyof LiveEventMap;
export interface LiveEvent<T extends LiveEventType = LiveEventType> {
  type: T;
  data: LiveEventMap[T];
}

/**
 * Reads the SSE stream with fetch (EventSource cannot send credentials headers; the session cookie goes along as on
 * every API call, and no token is ever put in the URL). Reconnects with backoff 1s → 30s.
 */
@Injectable({ providedIn: 'root' })
export class LiveEvents {
  readonly status = signal<'connected' | 'reconnecting' | 'offline'>('reconnecting');
  readonly lastEventAt = signal<number | null>(null);
  private readonly events = new Subject<LiveEvent>();
  private failures = 0;

  constructor() {
    void this.connect();
  }

  on<T extends LiveEventType>(...types: T[]): Observable<LiveEvent<T>> {
    return this.events.pipe(filter((e): e is LiveEvent<T> => types.includes(e.type as T)));
  }

  private async connect(): Promise<void> {
    try {
      const res = await fetch('/api/events', { headers: { Accept: 'text/event-stream' }, credentials: 'same-origin' });
      if (!res.ok || !res.body || !res.headers.get('content-type')?.includes('text/event-stream')) throw new Error(`HTTP ${res.status}`);
      this.failures = 0;
      this.status.set('connected');
      this.events.next({ type: 'open', data: {} });
      const reader = res.body.pipeThrough(new TextDecoderStream()).getReader();
      let buffer = '';
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += value;
        const blocks = buffer.split(/\r?\n\r?\n/);
        buffer = blocks.pop() ?? '';
        blocks.forEach((b) => this.dispatch(b));
      }
      throw new Error('stream closed');
    } catch {
      this.failures++;
      this.status.set(this.failures >= 3 ? 'offline' : 'reconnecting');
      setTimeout(() => void this.connect(), Math.min(30_000, 1000 * 2 ** (this.failures - 1)));
    }
  }

  private dispatch(block: string): void {
    let type = '';
    const data: string[] = [];
    for (const line of block.split(/\r?\n/)) {
      if (line.startsWith('event:')) type = line.slice(6).trim();
      else if (line.startsWith('data:')) data.push(line.slice(5).trimStart());
    }
    if (!type || type === 'hello' || !data.length) return; // ": ping" heartbeats have neither
    try {
      this.lastEventAt.set(Date.now());
      this.events.next({ type: type as LiveEventType, data: JSON.parse(data.join('\n')) });
    } catch {
      /* not JSON: ignore */
    }
  }
}

/** Case ids that changed in the last 2.5s, for the row highlight (the .flash class honours reduced motion). */
export function changedCases(live: LiveEvents): () => Set<string> {
  const ids = signal(new Set<string>());
  const sub = live.on('case.updated', 'decision.recorded', 'input.created').subscribe(({ data }) => {
    ids.update((s) => new Set(s).add(data.caseId));
    setTimeout(() => ids.update((s) => { const n = new Set(s); n.delete(data.caseId); return n; }), 2500);
  });
  inject(DestroyRef).onDestroy(() => sub.unsubscribe());
  return ids.asReadonly();
}

/** "● Live · updated 12s ago": connection state plus the age of the data on screen. */
@Component({
  selector: 'app-live-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="live-badge" [class]="'live-badge live-' + live.status()"><span class="live-dot" aria-hidden="true"></span>{{ text() }}</span>`,
  styles: `
    .live-badge { display: inline-flex; align-items: center; gap: var(--s-2); min-height: 32px; padding: 0 var(--s-3); border-radius: 999px;
      background: var(--surface); border: 1px solid var(--line); color: var(--ink-600); font-size: var(--t-sm); font-variant-numeric: tabular-nums; white-space: nowrap; }
    .live-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--ink-500); }
    .live-connected { color: var(--risk-low); }
    .live-connected .live-dot { background: var(--risk-low); box-shadow: 0 0 0 3px var(--risk-low-bg); }
    .live-reconnecting .live-dot { background: var(--risk-medium); }
  `,
})
export class LiveBadge {
  protected readonly live = inject(LiveEvents);
  /** When the data on screen was last loaded (ms). */
  readonly at = input<number | null>(null);
  private readonly now = signal(Date.now());

  constructor() {
    const t = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(t));
  }

  protected readonly text = computed(() => {
    const status = this.live.status();
    const at = Math.max(this.at() ?? 0, this.live.lastEventAt() ?? 0);
    const age = at ? Math.max(0, Math.round((this.now() - at) / 1000)) : null;
    const ago = age === null ? '' : age < 60 ? ` · updated ${age}s ago` : ` · updated ${Math.round(age / 60)} min ago`;
    return status === 'connected' ? `Live${ago}` : status === 'reconnecting' ? `Reconnecting…${ago}` : `Offline, not live${ago}`;
  });
}
