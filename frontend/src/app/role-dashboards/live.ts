import { DestroyRef, inject, signal } from '@angular/core';

/** One live-events service for the whole app: Ledio's LiveEvents in session.ts (#64, #63). */
export { LiveEvents, type LiveEvent, type LiveEventMap, type LiveEventType } from '../session';
import { LiveEvents } from '../session';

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
