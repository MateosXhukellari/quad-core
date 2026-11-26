import { Injectable, signal } from '@angular/core';
import { Observable, Subject, filter } from 'rxjs';

/*
 * The live-events stream (#61) the role dashboards need. Who is signed in comes from MetaStore.me() (#24).
 * Pages only use `status()`, `lastEventAt()` and `on(type)`, so the insides can change without touching them.
 */

/** Event names and payloads from #61. */
export interface LiveEventMap {
  'case.updated': { caseId: string; risk: string; suggestedLevel: string; reason: string; at: string };
  'input.created': { inputId: number; caseId: string; role: string; type: string; authorName: string; at: string };
  'input.acknowledged': { inputId: number; caseId: string; acknowledgedBy: string; at: string };
  'decision.recorded': { caseId: string; type: string; decidedLevel: string | null; decidedBy: string; at: string };
  /** Emitted locally on every (re)connect: the stream has no replay, so pages re-fetch what they show. */
  open: Record<string, never>;
}
export type LiveEventType = keyof LiveEventMap;
export interface LiveEvent<T extends LiveEventType = LiveEventType> {
  type: T;
  data: LiveEventMap[T];
  at: number;
}

/**
 * GET /api/events (SSE, #61), read with fetch because EventSource cannot send a bearer header. Reconnects with
 * backoff (1s → 30s). The login session cookie authenticates it; a bearer token is sent only if `token` supplies one.
 * `status` is connected / reconnecting / offline (after 3 failed tries in a row; it keeps trying).
 */
@Injectable({ providedIn: 'root' })
export class LiveEvents {
  readonly status = signal<'connected' | 'reconnecting' | 'offline'>('reconnecting');
  readonly lastEventAt = signal<number | null>(null);
  /** Supplies the bearer token once Keycloak (#58) is wired; no header until then. */
  static token: () => string | null = () => null;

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
      const token = LiveEvents.token();
      const res = await fetch('/api/events', {
        headers: { Accept: 'text/event-stream', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
        credentials: 'same-origin',
      });
      if (!res.ok || !res.body || !res.headers.get('content-type')?.includes('text/event-stream')) throw new Error(`HTTP ${res.status}`);
      this.failures = 0;
      this.status.set('connected');
      this.events.next({ type: 'open', data: {}, at: Date.now() });
      const reader = res.body.pipeThrough(new TextDecoderStream()).getReader();
      let buffer = '';
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += value;
        let cut: number;
        while ((cut = buffer.search(/\r?\n\r?\n/)) >= 0) {
          this.dispatch(buffer.slice(0, cut));
          buffer = buffer.slice(cut).replace(/^\r?\n\r?\n/, '');
        }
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
      if (line.startsWith(':')) continue; // heartbeat comment
      if (line.startsWith('event:')) type = line.slice(6).trim();
      else if (line.startsWith('data:')) data.push(line.slice(5).trimStart());
    }
    if (!data.length || type === 'hello') return;
    try {
      const parsed = JSON.parse(data.join('\n'));
      const name = (type || parsed.type) as LiveEventType;
      const payload = parsed.type && parsed.data ? parsed.data : parsed;
      this.lastEventAt.set(Date.now());
      this.events.next({ type: name, data: payload, at: Date.now() });
    } catch {
      /* not JSON: ignore */
    }
  }
}
