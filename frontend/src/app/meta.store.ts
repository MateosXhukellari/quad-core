import { Injectable, computed, inject, signal } from '@angular/core';
import { rxResource, toSignal } from '@angular/core/rxjs-interop';
import { catchError, forkJoin, map, of } from 'rxjs';
import { Api, AuditEvent, CaseSummary, CoordinatorDecision, DataQuality, Me, Meta } from './api';
import { LiveEvents } from './session';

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
 * The case list, shared by the pages and the header's decide count (one request, not two). Reload it after
 * anything that changes a row: a decision or a re-analysis.
 */
@Injectable({ providedIn: 'root' })
export class CaseStore {
  private readonly api = inject(Api);
  readonly cases = rxResource({ stream: () => this.api.cases() });
  readonly list = computed<CaseSummary[]>(() => (this.cases.hasValue() ? this.cases.value() : []));
}

/** "Ask Access Support to provision Leo's Helix account (requested 07-Oct, …)" → a ≤ 60-character headline. */
export function headline(text: string): string {
  const cut = text.split(/\s[(—–]|[.;]\s/)[0].trim();
  return cut.length <= 60 ? cut : cut.slice(0, 57).replace(/\s+\S*$/, '') + '…';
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

/** Audit events that bring new information to a case: stakeholder inputs, TL validations, line-manager notes. */
export const isNewInfo = (e: AuditEvent): boolean =>
  e.eventType === 'TECH_VALIDATION' || e.eventType === 'BLOCKER_NOTE' || (e.eventType.startsWith('INPUT_') && e.eventType !== 'INPUT_ACKNOWLEDGED');

/**
 * #100 Part 3: does this case need the coordinator's decision, and why (plain words)? null = no.
 * (a) no decision and (AI ≠ tracker or open conflicts); (b) the AI level moved since the decision;
 * (c) new inputs, validations or notes arrived after the decision.
 */
export function decideWhy(c: CaseSummary, official: CoordinatorDecision | null, audit: AuditEvent[], level: (code: string) => string): string | null {
  if (!official) {
    const why = [];
    if (c.mismatch) {
      why.push(c.suggestedLevel === 'CANNOT_ASSESS' ? `Tracker says ${c.trackerStatus}, but data is missing to confirm it` : `AI says ${c.suggestedLevelLabel}, tracker says ${c.trackerStatus}`);
    }
    if (c.conflicts) why.push(c.conflicts === 1 ? '1 conflicting update to settle' : `${c.conflicts} conflicting updates to settle`);
    return why.length ? why.join(' · ') : null;
  }
  if (official.aiSuggestedLevel !== c.suggestedLevel) {
    return `AI now says ${c.suggestedLevelLabel}; you decided when it said ${level(official.aiSuggestedLevel)}`;
  }
  const after = audit.filter((e) => e.caseId === c.caseId && isNewInfo(e) && Date.parse(e.at) > Date.parse(official.decidedAt));
  if (!after.length) return null;
  return after.some((e) => e.eventType === 'TECH_VALIDATION' || e.eventType === 'INPUT_READINESS_VALIDATED')
    ? 'TL validated after your decision'
    : `${after.length} new ${after.length === 1 ? 'input' : 'inputs'} after your decision`;
}

/**
 * The cases where a decision matters (#100 Part 3), for the Today page, the bell and the sidebar badge.
 * shortcut: computed client-side from /api/cases, /api/audit and each decided case's /decisions; switch to
 * /api/today.decide (#99) when it lands (same rules).
 */
@Injectable({ providedIn: 'root' })
export class DecideStore {
  private readonly api = inject(Api);
  private readonly meta = inject(MetaStore);
  private readonly cases = inject(CaseStore);
  readonly enabled = computed(() => this.meta.can('decisions:write') && this.meta.can('audit:read'));
  readonly audit = rxResource({ params: () => this.enabled() || undefined, stream: () => this.api.audit() });
  /** Re-fetched only when a decided case or its level changes. */
  private readonly decidedKey = computed(() =>
    this.enabled() ? this.cases.list().filter((c) => c.officialLevel).map((c) => `${c.caseId}:${c.officialLevel}`).join(',') : undefined,
  );
  readonly officials = rxResource({
    params: () => this.decidedKey(),
    stream: ({ params }) => {
      const ids = params ? params.split(',').map((k) => k.split(':')[0]) : [];
      return ids.length
        ? forkJoin(Object.fromEntries(ids.map((id) => [id, this.api.decisions(id).pipe(map((d) => d.official))])))
        : of({} as Record<string, CoordinatorDecision | null>);
    },
  });
  readonly list = computed(() => {
    if (!this.enabled()) return [];
    const officials = this.officials.value() ?? {};
    const audit = this.audit.value() ?? [];
    return this.cases.list().flatMap((c) => {
      if (c.officialLevel && !(c.caseId in officials)) return []; // decided; its record is still loading
      const why = decideWhy(c, officials[c.caseId] ?? null, audit, (l) => this.meta.level(l));
      return why ? [{ c, why, official: officials[c.caseId] ?? null }] : [];
    });
  });

  constructor() {
    // the case list itself is refreshed by the page that shows it (Today, Cases); only the audit trail is ours
    inject(LiveEvents).on('case.updated', 'decision.recorded', 'input.created').subscribe(() => this.enabled() && this.audit.reload());
  }

  reload(): void {
    if (!this.enabled()) return;
    this.cases.cases.reload();
    this.audit.reload();
  }
}
