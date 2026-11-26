import { RoleInputPayloads, RoleInputType } from '../api';

/** What the page knows about the case, used to fill the choices (systems, findings, levels…). */
export interface RoleInputContext {
  employeeName: string;
  systems?: readonly string[];
  findings?: readonly { id: string; title: string }[];
  project?: string | null;
  role?: string | null;
  startDate?: string | null;
  movement?: string | null;
  /** Readiness levels in rank order (MetaStore.levels()). */
  levels?: readonly { code: string; label: string }[];
  /** Movement types (code → label, Meta.movementTypes). */
  movements?: Readonly<Record<string, string>>;
}

export interface Choice {
  value: string;
  label: string;
}

export interface FieldDef {
  key: string;
  label: string;
  kind: 'select' | 'text' | 'textarea' | 'date' | 'lines';
  hint?: string;
  required: boolean;
  maxLength?: number;
  choices?: (ctx: RoleInputContext) => Choice[];
  /** Initial value from the context. */
  initial?: (ctx: RoleInputContext) => string;
}

export type Values = Record<string, string>;

export interface FormDef<T extends RoleInputType = RoleInputType> {
  title: (ctx: RoleInputContext) => string;
  /** What this input does, in one line under the title. */
  intro: string;
  trigger: string;
  fields: FieldDef[];
  note: { label: string; hint: string; required: boolean };
  payload: (v: Values) => RoleInputPayloads[T];
  /** One-line summary for the confirm step and the success toast. */
  summary: (v: Values, ctx: RoleInputContext) => string;
}

const NOTE_MAX = 1000;
export const noteMax = NOTE_MAX;

const lines = (s: string) => s.split('\n').map((x) => x.trim()).filter(Boolean);

/** Fields people may report as missing (HR, INFO_MISSING). */
const MISSING_FIELDS: Choice[] = [
  { value: 'project', label: 'Project' },
  { value: 'role', label: 'Role' },
  { value: 'manager', label: 'Manager' },
  { value: 'startDate', label: 'Start date' },
  { value: 'movement', label: 'Movement type' },
];

/** One form per input type from #60. The server re-checks the role and the payload. */
export const ROLE_INPUT_FORMS: { [T in RoleInputType]: FormDef<T> } = {
  ACCESS_CONFIRMED: {
    title: () => 'Confirm an account works',
    intro: 'Tell the PMO you have signed in and used this system. It counts as your own report; Access Support still confirms it.',
    trigger: 'I can use it',
    fields: [{
      key: 'system', label: 'System', kind: 'select', required: true,
      choices: (c) => (c.systems ?? []).map((s) => ({ value: s, label: s })),
    }],
    note: { label: 'What did you do with it? (optional)', hint: 'For example "Opened a ticket in Helix".', required: false },
    payload: (v) => ({ system: v['system'] }),
    summary: (v) => `${v['system']} works for you`,
  },
  QUESTION: {
    title: () => 'Ask the PMO a question',
    intro: 'Your question goes to the onboarding coordinator and is kept on your case.',
    trigger: 'Ask a question',
    fields: [{ key: 'text', label: 'Your question', kind: 'textarea', required: true, maxLength: NOTE_MAX }],
    note: { label: 'Anything else? (optional)', hint: '', required: false },
    payload: (v) => ({ text: v['text'].trim() }),
    summary: (v) => `Question: "${clip(v['text'])}"`,
  },
  BLOCKER_RESOLVED: {
    title: (c) => `Mark a blocker resolved for ${c.employeeName}`,
    intro: 'The case is re-analysed with your statement as evidence. The PMO still decides the official status.',
    trigger: 'Mark blocker resolved',
    fields: [{
      key: 'findingId', label: 'Blocker', kind: 'select', required: true,
      choices: (c) => (c.findings ?? []).map((f) => ({ value: f.id, label: f.title })),
    }],
    note: { label: 'How was it resolved?', hint: 'One or two sentences the PMO can quote.', required: true },
    payload: (v) => ({ findingId: v['findingId'] }),
    summary: (v, c) => `Resolved: ${c.findings?.find((f) => f.id === v['findingId'])?.title ?? v['findingId']}`,
  },
  ROLE_CONFIRMED: {
    title: (c) => `Confirm ${c.employeeName}'s project and role`,
    intro: 'Fills in or corrects the project and role the tracker shows. The tracker itself is not changed.',
    trigger: 'Confirm project and role',
    fields: [
      { key: 'project', label: 'Project', kind: 'text', required: true, maxLength: 120, initial: (c) => c.project ?? '' },
      { key: 'role', label: 'Role', kind: 'text', required: true, maxLength: 120, initial: (c) => c.role ?? '' },
    ],
    note: { label: 'Note (optional)', hint: '', required: false },
    payload: (v) => ({ project: v['project'].trim(), role: v['role'].trim() }),
    summary: (v) => `Project ${v['project'].trim()}, role ${v['role'].trim()}`,
  },
  READINESS_VALIDATED: {
    title: (c) => `Validate ${c.employeeName}'s readiness`,
    intro: 'As the technical owner, your validation can lift the "no technical-owner validation" cap. The PMO still records the official status.',
    trigger: 'Validate readiness',
    fields: [{
      key: 'level', label: 'Readiness level you observed', kind: 'select', required: true,
      choices: (c) => (c.levels ?? []).filter((l) => !['CANNOT_ASSESS', 'NOT_STARTED'].includes(l.code)).map((l) => ({ value: l.code, label: l.label })),
    }],
    note: { label: 'What did you see them do?', hint: 'Final readiness needs observed execution. Name the task or ticket.', required: true },
    payload: (v) => ({ level: v['level'] }),
    summary: (v, c) => `Validated as ${c.levels?.find((l) => l.code === v['level'])?.label ?? v['level']}`,
  },
  KT_PLAN: {
    title: (c) => `Share the KT plan for ${c.employeeName}`,
    intro: 'Gives the case knowledge-transfer evidence. One topic per line.',
    trigger: 'Share KT plan',
    fields: [{ key: 'topics', label: 'Topics', kind: 'lines', required: true, maxLength: NOTE_MAX, hint: 'One topic per line, for example "Atlas deployment pipeline".' }],
    note: { label: 'Note (optional)', hint: 'Sessions booked, documentation links…', required: false },
    payload: (v) => ({ topics: lines(v['topics']) }),
    summary: (v) => `KT plan with ${lines(v['topics']).length} ${lines(v['topics']).length === 1 ? 'topic' : 'topics'}`,
  },
  START_CONFIRMED: {
    title: (c) => `Confirm ${c.employeeName}'s start`,
    intro: 'Confirms the start date and movement type HR has on record.',
    trigger: 'Confirm start',
    fields: [
      { key: 'startDate', label: 'Start date', kind: 'date', required: true, initial: (c) => c.startDate ?? '' },
      {
        key: 'movement', label: 'Movement type', kind: 'select', required: true, initial: (c) => c.movement ?? '',
        choices: (c) => Object.entries(c.movements ?? {}).map(([value, label]) => ({ value, label })),
      },
    ],
    note: { label: 'Note (optional)', hint: '', required: false },
    payload: (v) => ({ startDate: v['startDate'], movement: v['movement'] }),
    summary: (v, c) => `Starts ${v['startDate']}, ${c.movements?.[v['movement']] ?? v['movement']}`,
  },
  INFO_MISSING: {
    title: (c) => `Flag missing information for ${c.employeeName}`,
    intro: 'Tells the PMO which piece of onboarding information is missing, so it can be chased.',
    trigger: 'Flag missing info',
    fields: [{ key: 'field', label: 'What is missing', kind: 'select', required: true, choices: () => MISSING_FIELDS }],
    note: { label: 'Who should provide it? (optional)', hint: '', required: false },
    payload: (v) => ({ field: v['field'] }),
    summary: (v) => `Missing: ${MISSING_FIELDS.find((f) => f.value === v['field'])?.label ?? v['field']}`,
  },
};

function clip(s: string, n = 60): string {
  const t = s.trim().replace(/\s+/g, ' ');
  return t.length > n ? t.slice(0, n - 1) + '…' : t;
}

/** The first problem with a field's value, or null. */
export function fieldError(f: FieldDef, value: string, ctx: RoleInputContext): string | null {
  const v = (value ?? '').trim();
  if (f.required && !v) return f.kind === 'select' ? `Choose ${f.label.toLowerCase()}.` : `Enter ${f.label.toLowerCase()}.`;
  if (f.maxLength && v.length > f.maxLength) return `Keep it under ${f.maxLength} characters (now ${v.length}).`;
  if (f.kind === 'select' && v && f.choices && !f.choices(ctx).some((c) => c.value === v)) return `Choose one of the listed options.`;
  if (f.kind === 'date' && v && Number.isNaN(Date.parse(v))) return 'Enter a date as YYYY-MM-DD.';
  if (f.kind === 'lines' && f.required && !lines(v).length) return 'Add at least one topic.';
  return null;
}
