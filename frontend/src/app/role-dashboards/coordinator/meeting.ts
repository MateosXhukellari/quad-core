import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, signal, viewChild } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { LucideCheck, LucideCopy, LucideGavel, LucideMail, LucidePresentation, LucidePrinter, LucideTriangleExclamationPoint } from '@lucide/angular';
import { tap } from 'rxjs';
import { Api, CaseSummary, LEVEL_WORD, NextAction, Overview } from '../../api';
import { CaseStore, DecideStore, MetaStore, ToastStore, initials } from '../../meta.store';
import { ReadinessStepper, band } from '../../dashboard/readiness-stepper';
import { LiveEvents, changedCases } from '../live';
import { AgendaItem, AssignedAction, Present } from './present';
import { HeadlinePipe } from '../../ui';
import { RiskMatrix } from '../risk-matrix';
import { StaleStrip } from '../stale-strip';

type Group = 'blocked' | 'risk' | 'track' | 'ready';
const GROUPS: { key: Group; label: string; hint: string }[] = [
  { key: 'blocked', label: 'Blocked', hint: 'work cannot start: access or status blocks it' },
  { key: 'risk', label: 'At risk', hint: 'high risk: a gap, stale row or conflict needs action' },
  { key: 'track', label: 'On track', hint: 'progressing, nothing urgent' },
  { key: 'ready', label: 'Ready', hint: 'ready with support or better' },
];
const PRIORITY = { HIGH: 0, MEDIUM: 1, LOW: 2 };
const FEEDS = { input: 'Inputs', decision: 'Decisions', analysis: 'Re-analyses' } as const;

/** Plain-text "who to chase" list for the meeting notes. */
export function followUpText(ov: Overview, role: (code: string) => string, date: (d: string) => string): string {
  const lines = [`Onboarding follow-ups, status meeting of ${date(ov.asOf)}`, ''];
  for (const o of ov.blockersByOwnerRole) {
    lines.push(`${role(o.ownerRole)} (${o.open} open)`);
    for (const t of o.top) lines.push(`- ${t.employee} (${t.caseId}): ${t.title}${t.dueDate ? `, due ${date(t.dueDate)}` : ''}, ${LEVEL_WORD[t.priority].toLowerCase()} priority`);
    lines.push('');
  }
  return lines.join('\n').trim();
}

/**
 * PMO meeting view (#66): the screen the coordinator opens in a status meeting. Without opening a case it answers how
 * many are ready, what is blocked and who owns it, what changed since the last meeting, and what to decide today.
 * Data: /api/overview?since= (#62), the case list and the open actions, fetched in parallel; live via #61.
 */
@Component({
  selector: 'app-meeting',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DatePipe, HeadlinePipe, RiskMatrix, StaleStrip, ReadinessStepper, Present, LucideCheck, LucideCopy, LucideGavel, LucideMail, LucidePresentation, LucidePrinter, LucideTriangleExclamationPoint],
  templateUrl: './meeting.html',
  styleUrl: './meeting.css',
})
export class Meeting {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly toasts = inject(ToastStore);
  protected readonly store = inject(MetaStore);
  private readonly caseStore = inject(CaseStore);
  /** #100 Part 3: "awaiting your decision" means a decision matters here, not every undecided case. */
  private readonly decide = inject(DecideStore);
  private readonly live = inject(LiveEvents);

  /** Query string (withComponentInputBinding): ?since=YYYY-MM-DD, ?group= board filter, ?feed= activity filter. */
  readonly since = input<string>();
  readonly group = input<string>();
  readonly feed = input<string>();
  /** ?tab=overview: the long prep view (#100 Part 4); the default tab is the meeting itself (agenda, chase, minutes). */
  readonly tab = input<string>();
  protected readonly overviewTab = computed(() => this.tab() === 'overview');
  /** ?start=1 (Today's "Start meeting"): open the meeting flow as soon as the agenda is ready. */
  readonly start = input<string>();

  /** The meeting minutes (#100 Part 4), kept in this browser until Send to owners (#97) exists. */
  protected readonly minutes = signal<Minutes>(loadMinutes());

  protected readonly loadedAt = signal<number | null>(null);
  /** Activity newer than the previous load gets the live highlight ('' on the first load: nothing is new). */
  protected readonly freshSince = signal('');
  private prevNewest = '';
  protected readonly overview = rxResource({
    params: () => this.since() || null,
    stream: ({ params }) =>
      this.api.overview(params).pipe(
        tap((ov) => {
          this.loadedAt.set(Date.now());
          this.freshSince.set(this.prevNewest);
          this.prevNewest = ov.activity[0]?.at ?? '';
        }),
      ),
  });
  protected readonly actions = rxResource({ stream: () => this.api.actions() });
  protected readonly changed = changedCases(this.live);
  protected readonly cases = this.caseStore.list;
  protected readonly ov = computed(() => (this.overview.hasValue() ? this.overview.value() : null));
  protected readonly word = LEVEL_WORD;
  protected readonly low = { HIGH: 'high', MEDIUM: 'medium', LOW: 'low' } as const;
  protected readonly groups = GROUPS;
  protected readonly feeds = Object.entries(FEEDS) as [keyof typeof FEEDS, string][];
  protected readonly copyFailed = signal<string | null>(null);
  private readonly present = viewChild.required(Present);
  private readonly fallback = viewChild<ElementRef<HTMLTextAreaElement>>('fallback');

  /** Each case's most urgent open action (priority, then due date). */
  private readonly nextByCase = computed(() => {
    const m = new Map<string, NextAction>();
    const all = (this.actions.hasValue() ? this.actions.value() : []).flatMap((g) => g.actions.map((a) => a.action));
    all.sort((a, b) => PRIORITY[a.priority] - PRIORITY[b.priority] || a.dueDate.localeCompare(b.dueDate));
    for (const a of all) if (!m.has(a.caseId)) m.set(a.caseId, a);
    return m;
  });

  protected readonly rows = computed(() => {
    const ov = this.ov();
    const blocked = new Set(ov?.blocked ?? []);
    const next = this.nextByCase();
    return this.cases().map((c) => {
      const g: Group = blocked.has(c.caseId) ? 'blocked' : band(c.suggestedLevel) >= 3 ? 'ready' : c.risk === 'HIGH' ? 'risk' : 'track';
      return {
        c, g, initials: initials(c.employee), next: next.get(c.caseId) ?? null,
        days: -(this.store.daysFromAsOf(c.startDate) ?? 0),
        done: Math.round((c.checklistConfirmed / (c.checklistTotal || 11)) * 100),
      };
    });
  });

  protected readonly board = computed(() => {
    const only = this.group();
    return GROUPS.filter((g) => !only || g.key === only).map((g) => ({ ...g, rows: this.rows().filter((r) => r.g === g.key) }));
  });
  protected readonly count = computed(() => Object.fromEntries(GROUPS.map((g) => [g.key, this.rows().filter((r) => r.g === g.key).length])) as Record<Group, number>);

  /** Auto-ordered: a decision that matters first (#100), then high risk, then stale; each case once. */
  protected readonly agenda = computed<AgendaItem[]>(() => {
    const ov = this.ov();
    if (!ov) return [];
    const awaiting = new Map(this.decide.list().map((d) => [d.c.caseId, d.why]));
    const stale = new Set(ov.stale);
    const rank = (c: CaseSummary): 0 | 1 | 2 | 3 => (awaiting.has(c.caseId) ? 0 : c.risk === 'HIGH' ? 1 : stale.has(c.caseId) ? 2 : 3);
    const kinds = ['decide', 'high', 'stale'] as const;
    return this.rows()
      .filter((r) => rank(r.c) < 3)
      .sort((a, b) => rank(a.c) - rank(b.c) || +b.c.blocked - +a.c.blocked)
      .map((r) => ({ ...r, kind: kinds[rank(r.c) as 0 | 1 | 2], why: this.why(r.c, awaiting.get(r.c.caseId) ?? null, stale.has(r.c.caseId)) }));
  });

  protected readonly ready = computed(() => this.rows().filter((r) => r.g === 'ready').length);
  protected readonly decideToday = computed(() => this.decide.list().length);
  protected readonly upcoming = computed(() => (this.ov()?.upcomingActions ?? []).slice(0, 8));
  protected readonly topChase = computed(() => this.ov()?.blockersByOwnerRole[0] ?? null);

  protected readonly projectBars = computed(() => {
    const p = this.ov()?.byProject ?? [];
    const max = Math.max(1, ...p.map((x) => x.cases));
    return p.map((x) => ({ ...x, name: x.project ?? 'No project', w: (x.cases / max) * 100, hw: (x.highRisk / max) * 100 }));
  });

  protected readonly activity = computed(() => {
    const f = this.feed();
    return (this.ov()?.activity ?? []).filter((a) => !f || a.kind === f).slice(0, 12);
  });

  constructor() {
    effect(() => localStorage.setItem(MINUTES_KEY, JSON.stringify(this.minutes())));
    let started = false;
    effect(() => {
      if (!started && this.start() && this.agenda().length) {
        started = true;
        setTimeout(() => this.openPresent(0));
      }
    });
    this.live
      .on('case.updated', 'decision.recorded', 'input.created', 'input.acknowledged', 'open')
      .pipe(takeUntilDestroyed())
      .subscribe((e) => {
        if (e.type === 'open' && !this.loadedAt()) return;
        this.overview.reload();
        this.actions.reload();
        if (e.type !== 'input.acknowledged') this.caseStore.cases.reload();
      });
  }

  protected setSince(value: string): void {
    this.router.navigate([], { queryParams: { since: value || null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected openPresent(i = 0): void {
    this.minutes.update((m) => ({ ...m, ended: false, date: m.date || new Date().toISOString() }));
    this.present().open(i);
  }

  protected onDecided({ item, decision }: { item: AgendaItem; decision: { decidedLevel: string | null; reason: string; decidedBy: string } }): void {
    const line = { caseId: item.c.caseId, employee: item.c.employee, level: this.store.level(decision.decidedLevel) || 'more info requested', reason: decision.reason, by: decision.decidedBy };
    this.minutes.update((m) => ({ ...m, decisions: [...m.decisions.filter((d) => d.caseId !== line.caseId), line] }));
  }

  protected onAssigned(a: AssignedAction): void {
    this.minutes.update((m) => ({ ...m, actions: [...m.actions, a] }));
  }

  protected onEnded(): void {
    this.minutes.update((m) => ({ ...m, ended: true }));
    setTimeout(() => document.getElementById('minutes')?.focus());
  }

  protected setMinutes(field: 'attendees' | 'questions', value: string): void {
    this.minutes.update((m) => ({ ...m, [field]: value }));
  }

  protected clearMinutes(): void {
    this.minutes.set(emptyMinutes());
  }

  protected minutesText(): string {
    const m = this.minutes();
    const fmt = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
    return [
      `Onboarding status meeting, ${m.date ? fmt.format(new Date(m.date)) : ''}`,
      `Attendees: ${m.attendees.trim() || 'not recorded'}`,
      '',
      `Decisions (${m.decisions.length}):`,
      ...m.decisions.map((d) => `- ${d.employee} (${d.caseId}): ${d.level}${d.reason ? `, because ${d.reason}` : ''} (by ${d.by})`),
      '',
      `Actions (${m.actions.length}):`,
      ...m.actions.map((a) => `- ${a.owner} · ${a.what} (${a.employee}) · due ${a.due ? fmt.format(new Date(a.due)) : 'not set'}`),
      '',
      `Open questions: ${m.questions.trim() || 'none'}`,
    ].join('\n');
  }

  protected copyMinutes(): void {
    void this.toasts.copy(this.minutesText());
  }

  /** Prints only the minutes (meeting.css hides the rest under .print-minutes). */
  protected printMinutes(): void {
    document.documentElement.classList.add('print-minutes');
    window.print();
    document.documentElement.classList.remove('print-minutes');
  }

  protected print(): void {
    window.print();
  }

  protected async copyFollowUps(): Promise<void> {
    const ov = this.ov();
    if (!ov) return;
    const fmt = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
    const text = followUpText(ov, (r) => this.store.role(r), (d) => fmt.format(new Date(d)));
    try {
      await navigator.clipboard.writeText(text);
      this.copyFailed.set(null);
      this.toasts.show('Follow-up list copied. Paste it into the meeting notes; nothing is sent automatically.');
    } catch {
      this.copyFailed.set(text);
      setTimeout(() => this.fallback()?.nativeElement.select());
      this.toasts.show("Couldn't copy: the browser blocked clipboard access. The list is selected below the button, press Ctrl+C (Cmd+C on Mac).", 'error');
    }
  }

  private why(c: CaseSummary, decideWhy: string | null, stale: boolean): string {
    if (decideWhy) return `Decide: ${decideWhy}.`;
    const parts: string[] = [];
    if (c.blocked) parts.push('blocked: access not usable or status blocked');
    if (c.missingInfo) parts.push('project, role or manager missing');
    if (c.conflicts) parts.push(`${c.conflicts} conflicting update${c.conflicts > 1 ? 's' : ''}`);
    if (stale) parts.push(`tracker not updated for ${-(this.store.daysFromAsOf(c.lastUpdate) ?? 0)} days`);
    if (c.mismatch) parts.push('tracker differs from evidence');
    const head = c.risk === 'HIGH' ? 'High risk' : 'Stale';
    return parts.length ? `${head}, ${parts.join('; ')}.` : `${head}.`;
  }
}

const MINUTES_KEY = 'copilot.meeting.minutes';

interface Minutes {
  date: string;
  ended: boolean;
  attendees: string;
  questions: string;
  decisions: { caseId: string; employee: string; level: string; reason: string; by: string }[];
  actions: AssignedAction[];
}

function emptyMinutes(): Minutes {
  return { date: '', ended: false, attendees: '', questions: '', decisions: [], actions: [] };
}

function loadMinutes(): Minutes {
  try {
    return { ...emptyMinutes(), ...JSON.parse(localStorage.getItem(MINUTES_KEY) ?? '{}') };
  } catch {
    return emptyMinutes();
  }
}
