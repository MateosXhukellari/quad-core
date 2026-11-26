import { Injectable, computed, inject, signal } from '@angular/core';
import { rxResource, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { Api, CaseSummary, DataQuality, Me, Meta } from './api';

/** Loaded once: AI mode, as-of date, data-quality report and the server's display labels for enum values. */
@Injectable({ providedIn: 'root' })
export class MetaStore {
  private readonly api = inject(Api);
  readonly meta = toSignal<Meta | undefined>(this.api.meta());
  /** The logged-in person (#24); the API enforces the same rules, this only hides what would be refused. */
  readonly me = toSignal<Me | undefined>(this.api.me());

  can(permission: string): boolean {
    return this.me()?.permissions.includes(permission) ?? false;
  }

  /** Ingestion problems (#32), shown as a banner in the header. */
  /** Only coordinator and HR may read it (#24); for everyone else the banner simply stays hidden. */
  readonly dataQuality = toSignal<DataQuality | undefined>(this.api.dataQuality().pipe(catchError(() => of(undefined))));

  level(code: string | null | undefined): string {
    return this.lookup('readinessLevels', code);
  }

  role(code: string | null | undefined): string {
    return this.lookup('sourceRoles', code);
  }

  findingType(code: string | null | undefined): string {
    return this.lookup('findingTypes', code);
  }

  movement(code: string | null | undefined): string {
    return this.lookup('movementTypes', code);
  }

  /** Whole days from the dataset's as-of date to `date` (negative = in the past); null until meta has loaded. */
  daysFromAsOf(date: string): number | null {
    const asOf = this.meta()?.referenceDate;
    return asOf ? Math.round((Date.parse(date) - Date.parse(asOf)) / 86_400_000) : null;
  }

  /** "due today", "due tomorrow", "due in 3 days", "2 days overdue". */
  dueText(date: string): { text: string; overdue: boolean } {
    const n = this.daysFromAsOf(date);
    if (n === null) return { text: '', overdue: false };
    if (n < 0) return { text: n === -1 ? '1 day overdue' : `${-n} days overdue`, overdue: true };
    return { text: n === 0 ? 'due today' : n === 1 ? 'due tomorrow' : `due in ${n} days`, overdue: false };
  }

  /** Readiness levels in rank order, for the override drop-down. */
  levels(): { code: string; label: string }[] {
    const m = this.meta()?.readinessLevels ?? {};
    return Object.entries(m).map(([code, label]) => ({ code, label }));
  }

  private lookup(table: 'readinessLevels' | 'sourceRoles' | 'findingTypes' | 'movementTypes', code: string | null | undefined): string {
    if (!code) {
      return '';
    }
    return this.meta()?.[table][code] ?? code;
  }
}

export interface Toast {
  id: number;
  text: string;
  tone: 'ok' | 'error';
}

/** Short confirmations shown bottom-right and announced politely to screen readers (the region lives in the shell). */
@Injectable({ providedIn: 'root' })
export class ToastStore {
  readonly toasts = signal<Toast[]>([]);
  private next = 0;

  show(text: string, tone: Toast['tone'] = 'ok'): void {
    const id = ++this.next;
    this.toasts.update((t) => [...t.slice(-2), { id, text, tone }]);
    setTimeout(() => this.dismiss(id), tone === 'error' ? 8000 : 4000);
  }

  dismiss(id: number): void {
    this.toasts.update((t) => t.filter((x) => x.id !== id));
  }

  /** Copies a draft. When the browser blocks the clipboard (no permission, plain http) it says so instead of failing silently. */
  async copy(text: string, fallback?: HTMLTextAreaElement | null): Promise<boolean> {
    try {
      await navigator.clipboard.writeText(text);
      this.show('Draft copied. Paste it into your email; nothing is sent automatically.');
      return true;
    } catch {
      fallback?.focus();
      fallback?.select();
      this.show(
        fallback
          ? "Couldn't copy: the browser blocked clipboard access. The draft is selected, press Ctrl+C (Cmd+C on Mac)."
          : "Couldn't copy: the browser blocked clipboard access. Open the case to select the draft by hand.",
        'error',
      );
      return false;
    }
  }
}

/**
 * The case list, shared by the dashboard and the header's attention bell (one request, not two). Reload it after
 * anything that changes a row: a decision or a re-analysis.
 */
@Injectable({ providedIn: 'root' })
export class CaseStore {
  private readonly api = inject(Api);
  readonly cases = rxResource({ stream: () => this.api.cases() });
  readonly list = computed<CaseSummary[]>(() => (this.cases.hasValue() ? this.cases.value() : []));
  /** High-risk cases still waiting for the coordinator's decision: what the bell counts. */
  readonly attention = computed(() =>
    this.list()
      .filter((c) => c.risk === 'HIGH' && !c.officialLevel)
      .map((c) => ({ ...c, initials: initials(c.employee) })),
  );
}

/** "Leo Marin" → "LM": the initials avatar (the demo has no photos). */
export function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0].toUpperCase())
    .join('');
}
