import { Component, computed, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, map, of, startWith } from 'rxjs';
import { Api, CaseSummary } from '../api';
import { MetaStore } from '../meta.store';

type Flag = '' | 'blocked' | 'conflict' | 'stale' | 'missing' | 'mismatch';

type Load =
  | { state: 'loading' }
  | { state: 'error' }
  | { state: 'ok'; cases: CaseSummary[] };

const FLAGS: Record<Exclude<Flag, ''>, (c: CaseSummary) => boolean> = {
  blocked: (c) => c.blocked,
  conflict: (c) => c.conflicts > 0,
  stale: (c) => c.stale,
  missing: (c) => c.missingInfo,
  mismatch: (c) => c.mismatch,
};

/**
 * The coordinator's first screen: every case, highest risk first (the server's order), with the tracker status next to
 * the AI-suggested readiness. Filters live in the query string, so a filtered view can be linked and reloaded.
 */
@Component({
  selector: 'app-dashboard',
  imports: [RouterLink],
  templateUrl: './dashboard.html',
})
export class Dashboard {
  private readonly router = inject(Router);
  protected readonly store = inject(MetaStore);

  /** Bound from the query string (withComponentInputBinding). */
  readonly q = input<string>();
  readonly risk = input<string>();
  readonly flag = input<string>();

  protected readonly load = toSignal(
    inject(Api).cases().pipe(
      map((cases): Load => ({ state: 'ok', cases })),
      catchError(() => of<Load>({ state: 'error' })),
      startWith<Load>({ state: 'loading' }),
    ),
    { requireSync: true },
  );

  protected readonly all = computed(() => {
    const l = this.load();
    return l.state === 'ok' ? l.cases : [];
  });

  protected readonly rows = computed(() => {
    const q = (this.q() ?? '').trim().toLowerCase();
    const risk = this.risk() ?? '';
    const flag = (this.flag() ?? '') as Flag;
    return this.all().filter(
      (c) => (!risk || c.risk === risk) && (!flag || !FLAGS[flag] || FLAGS[flag](c)) && (!q || matches(c, q)),
    );
  });

  protected readonly tiles = computed(() => {
    const all = this.all();
    return {
      high: all.filter((c) => c.risk === 'HIGH').length,
      blocked: all.filter(FLAGS.blocked).length,
      conflict: all.filter(FLAGS.conflict).length,
      stale: all.filter(FLAGS.stale).length,
      mismatch: all.filter(FLAGS.mismatch).length,
    };
  });

  protected setFilter(name: 'q' | 'risk' | 'flag', value: string): void {
    this.router.navigate([], {
      queryParams: { [name]: value || null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }
}

function matches(c: CaseSummary, q: string): boolean {
  return [c.caseId, c.employee, c.project, c.manager, c.trackerStatus].some((v) => v?.toLowerCase().includes(q));
}
