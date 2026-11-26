import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { LiveEvents } from './live';

/** "● Live · updated 12s ago" in the top bar (#63): connection state plus the time of the last live event. */
@Component({
  selector: 'app-live-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="live-badge" [class]="'live-badge live-' + live.status()"><span class="live-dot" aria-hidden="true"></span><span class="live-text">{{ text() }}</span></span>`,
  styles: `
    .live-badge { display: inline-flex; align-items: center; gap: var(--s-2); min-height: 32px; padding: 0 var(--s-3); border-radius: 999px;
      background: var(--surface); border: 1px solid var(--line); color: var(--ink-600); font-size: var(--t-sm); font-variant-numeric: tabular-nums; white-space: nowrap; }
    .live-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--ink-500); }
    .live-connected { color: var(--risk-low); }
    .live-connected .live-dot { background: var(--risk-low); box-shadow: 0 0 0 3px var(--risk-low-bg); }
    .live-reconnecting .live-dot { background: var(--risk-medium); }
    @media (max-width: 640px) {
      .live-badge { padding: 0 var(--s-2); }
      .live-text { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
    }
  `,
})
export class LiveBadge {
  protected readonly live = inject(LiveEvents);
  private readonly now = signal(Date.now());

  constructor() {
    const t = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(t));
  }

  protected readonly text = computed(() => {
    const status = this.live.status();
    const at = this.live.lastEventAt();
    const age = at ? Math.max(0, Math.round((this.now() - at) / 1000)) : null;
    const ago = age === null ? '' : age < 60 ? ` · updated ${age}s ago` : ` · updated ${Math.round(age / 60)} min ago`;
    return status === 'connected' ? `Live${ago}` : status === 'reconnecting' ? `Reconnecting…${ago}` : `Offline, not live${ago}`;
  });
}
