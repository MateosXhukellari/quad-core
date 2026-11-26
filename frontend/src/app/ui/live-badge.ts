import { Component, DestroyRef, computed, inject, input, signal } from '@angular/core';

/** Connection state of the live-events stream (#61, LiveEvents from #63). */
export type LiveStatus = 'connected' | 'reconnecting' | 'offline';

const WORD: Record<LiveStatus, string> = { connected: 'Live', reconnecting: 'Reconnecting…', offline: 'Offline' };

/** "12s ago", "3 min ago", "2 h ago". */
export function agoText(ms: number): string {
  const s = Math.max(0, Math.round(ms / 1000));
  if (s < 60) return `${s}s ago`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m} min ago`;
  return `${Math.floor(m / 60)} h ago`;
}

/**
 * "● Live · updated 12s ago". Bind it to the LiveEvents service from #63:
 * `<app-live-badge [status]="live.status()" [lastEventAt]="live.lastEventAt()" />`.
 * The state is a word as well as a dot shape (● live, ◌ reconnecting, ○ offline). Only a change of state is announced
 * to screen readers, not the ticking clock.
 */
@Component({
  selector: 'app-live-badge',
  template: `
    <span class="live-badge" [class]="'live-badge live-' + status()" [attr.data-status]="status()" [title]="title()">
      <span class="live-dot" aria-hidden="true"></span>
      <span class="live-word">{{ word() }}</span>
      <span class="live-sep" aria-hidden="true">·</span>
      <span class="live-ago">{{ ago() }}</span>
    </span>
    <span class="sr-only" role="status">{{ word() }}</span>
  `,
})
export class LiveBadge {
  readonly status = input<LiveStatus>('offline');
  /** When the last event arrived (Date, ISO string or epoch ms); null before the first one. */
  readonly lastEventAt = input<Date | string | number | null>(null);

  private readonly now = signal(Date.now());

  constructor() {
    const timer = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected readonly word = computed(() => WORD[this.status()]);
  private readonly last = computed(() => {
    const v = this.lastEventAt();
    if (v === null || v === undefined || v === '') return null;
    const t = v instanceof Date ? v.getTime() : typeof v === 'number' ? v : Date.parse(v);
    return Number.isNaN(t) ? null : t;
  });
  protected readonly ago = computed(() => {
    const t = this.last();
    if (t === null) return this.status() === 'connected' ? 'waiting for updates' : 'no updates yet';
    return (this.status() === 'connected' ? 'updated ' : 'last update ') + agoText(this.now() - t);
  });
  protected readonly title = computed(() => {
    const t = this.last();
    const at = t === null ? 'No update received yet.' : `Last update at ${new Date(t).toLocaleTimeString()}.`;
    const why = {
      connected: 'Changes made by other roles appear here without reloading.',
      reconnecting: 'The live connection dropped; trying again. The page still works, it just does not update by itself.',
      offline: 'No live connection. Reload the page to see the latest changes.',
    }[this.status()];
    return `${why} ${at}`;
  });
}
