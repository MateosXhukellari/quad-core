import { Injectable, computed, inject, isDevMode, signal } from '@angular/core';
import { Observable, Subject, filter } from 'rxjs';
import { Api, Me, UserRole } from './api';

/*
 * Who is signed in (#59) and the live-events stream (#61), as the role dashboards need them.
 * Interim versions until the UI foundation (#63) lands: the pages only use `MeStore.me()/role()` and
 * `LiveEvents.status()/lastEventAt()/on(type)`, so #63 can replace the insides without touching them.
 */

const MOCK_KEY = 'onb.mockMe';
const MOCK_NAMES: Record<UserRole, string> = {
  EMPLOYEE: 'Leo Marin',
  LINE_MANAGER: 'Sara Neri',
  TECHNICAL_LEAD: 'Technical Lead (mock)',
  HR: 'HR (mock)',
  PMO_COORDINATOR: 'PMO Coordinator (mock)',
  MANAGEMENT: 'Management (mock)',
};

/**
 * GET /api/me. In development only, `?as=EMPLOYEE&case=ONB-002` or `?as=LINE_MANAGER&manager=Sara%20Neri` fakes the
 * signed-in user (kept for the browser tab), so pages can be built before Keycloak (#58) and /api/me (#59) exist.
 * Production builds never read `?as`.
 */
@Injectable({ providedIn: 'root' })
export class MeStore {
  private readonly api = inject(Api);
  /** undefined while loading, null when nobody is signed in or /api/me is not there yet. */
  readonly me = signal<Me | null | undefined>(undefined);
  readonly role = computed<UserRole | null>(() => this.me()?.roles?.[0] ?? null);
  readonly mocked = signal(false);

  constructor() {
    const mock = isDevMode() ? readMock() : null;
    if (mock) {
      this.mocked.set(true);
      this.me.set(mock);
      return;
    }
    this.api.me().subscribe({ next: (m) => this.me.set(m), error: () => this.me.set(null) });
  }

  has(role: UserRole): boolean {
    return this.me()?.roles?.includes(role) ?? false;
  }
}

function readMock(): Me | null {
  const q = new URLSearchParams(location.search);
  const as = q.get('as')?.toUpperCase() as UserRole | undefined;
  if (as && as in MOCK_NAMES) {
    const me: Me = {
      name: q.get('name') ?? MOCK_NAMES[as],
      roles: [as],
      caseId: as === 'EMPLOYEE' ? (q.get('case') ?? 'ONB-002') : null,
      managerName: as === 'LINE_MANAGER' ? (q.get('manager') ?? 'Sara Neri') : null,
    };
    sessionStorage.setItem(MOCK_KEY, JSON.stringify(me));
    return me;
  }
  const saved = sessionStorage.getItem(MOCK_KEY);
  return saved ? (JSON.parse(saved) as Me) : null;
}

/** Event names and payloads from #61. */
export interface LiveEventMap {
  'case.updated': { caseId: string; risk: string; suggestedLevel: string };
  'input.created': { inputId: number; caseId: string; role: UserRole; type: string; authorName: string };
  'input.acknowledged': { inputId: number };
  'decision.recorded': { caseId: string; type: string; decidedBy: string };
}
export type LiveEventType = keyof LiveEventMap;
export interface LiveEvent<T extends LiveEventType = LiveEventType> {
  type: T;
  data: LiveEventMap[T];
  at: number;
}

/**
 * GET /api/events (SSE, #61), read with fetch because EventSource cannot send a bearer header. Reconnects with
 * backoff (1s → 30s). `status` is connected / reconnecting / offline (after 3 failed tries in a row; it keeps trying).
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

  on<T extends LiveEventType>(type: T): Observable<LiveEvent<T>> {
    return this.events.pipe(filter((e): e is LiveEvent<T> => e.type === type));
  }

  private async connect(): Promise<void> {
    try {
      const token = LiveEvents.token();
      const res = await fetch('/api/events', {
        headers: { Accept: 'text/event-stream', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      });
      if (!res.ok || !res.body || !res.headers.get('content-type')?.includes('text/event-stream')) throw new Error(`HTTP ${res.status}`);
      this.failures = 0;
      this.status.set('connected');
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
    if (!data.length) return;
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
