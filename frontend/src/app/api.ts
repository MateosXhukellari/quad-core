import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, forkJoin, map, of } from 'rxjs';

/** Shapes returned by the Spring Boot API (al.hackathon.onboarding.web). Enum values are their Java names. */

export type Severity = 'LOW' | 'MEDIUM' | 'HIGH';
export type Confidence = 'LOW' | 'MEDIUM' | 'HIGH';

export interface Meta {
  aiMode: 'LIVE' | 'OFFLINE';
  aiOnline: boolean;
  aiModel: string;
  aiReason: string;
  referenceDate: string;
  /** In rank order. */
  readinessLevels: Record<string, string>;
  sourceRoles: Record<string, string>;
  findingTypes: Record<string, string>;
  movementTypes: Record<string, string>;
}

/** GET /api/cases row (web.CaseSummary): flat and display-ready; movement and suggestedLevelLabel are labels. */
export interface CaseSummary {
  caseId: string;
  employee: string;
  movement: string;
  project: string | null;
  manager: string | null;
  trackerStatus: string;
  lastUpdate: string;
  risk: Severity;
  stale: boolean;
  blocked: boolean;
  missingInfo: boolean;
  suggestedLevel: string;
  suggestedLevelLabel: string;
  confidence: Confidence;
  findings: number;
  conflicts: number;
  actions: number;
  checklistConfirmed: number;
  checklistTotal: number;
  aiMode: string;
  startDate: string;
  trackerLevel: string | null;
  mismatch: boolean;
  /** Set by the coordinator's latest decision; null until a human has decided. */
  officialLevel: string | null;
  /** Fictional test case from data/mock/ (#54), shown with a "mock" badge. */
  mock: boolean;
}

/** GET /api/data-quality (ingestion problems, issue #32). */
export interface DataQuality {
  casesLoaded: number;
  evidenceLoaded: number;
  problems: string[];
  problemCount: number;
  clean: boolean;
}

/** Where a piece of AI-assisted output came from (domain FactOrigin). */
export type Origin = 'LLM' | 'FIXTURE' | 'FALLBACK' | 'TRACKER' | 'RULE' | 'HUMAN' | 'HUMAN_INPUT';

/** The six stakeholder roles (Keycloak realm roles, #24). */
export type Role = 'EMPLOYEE' | 'HR' | 'PMO_COORDINATOR' | 'TECH_LEAD' | 'LINE_MANAGER' | 'MANAGEMENT';

/** GET /api/me: the logged-in person, their role badge, the login mode and what they may do. */
export interface Me {
  username: string;
  displayName: string;
  roles: Role[];
  role: Role | null;
  roleLabel: string | null;
  caseId: string | null;
  /** 'Keycloak' or 'Local fallback' */
  authMode: string;
  /** cases:read:all|hr|own, decisions:write, cases:reanalyze, actions:read, audit:read, validation:write, notes:write, ... */
  permissions: string[];
}

export interface Finding {
  id: string;
  caseId: string;
  type: string;
  qualifier: string | null;
  severity: Severity;
  title: string;
  detail: string;
  evidenceIds: string[];
}

export interface Claim {
  level: string;
  source: string;
  weight: number;
  date: string;
  evidenceId: string;
  quote: string;
}

export interface Conflict {
  id: string;
  domain: string;
  subject: string;
  resolvedLevel: string;
  winning: Claim;
  supporting: Claim[];
  rejected: Claim[];
  ruleApplied: string;
  severity: Severity;
  requiresHuman: boolean;
  note: string | null;
  explanation: string | null;
  explanationOrigin: Origin | null;
}

export interface EvidenceRef {
  evidenceId: string;
  quote: string;
  source: string;
}

export interface Readiness {
  suggestedLevel: string;
  confidence: Confidence;
  basis: string;
  supportingEvidence: EvidenceRef[];
  contradictingEvidence: EvidenceRef[];
  missingEvidence: string[];
  rulesApplied: string[];
  rationale: string | null;
  rationaleOrigin: Origin | null;
}

export type AccessState = 'REQUESTED' | 'APPROVED' | 'PROVISIONED' | 'USABLE';

export interface AccessRecord {
  system: string;
  requestedOn: string | null;
  reached: AccessState;
  latestSignal: string;
  gap: 'NONE' | 'AWAITING_APPROVAL' | 'NOT_PROVISIONED' | 'UNCONFIRMED_USE' | 'UNKNOWN';
  latestSource: string;
  latestDate: string;
  latestQuote: string;
  selfReportedOnly: boolean;
  evidenceIds: string[];
  complete: boolean;
}

export interface ChecklistResult {
  itemId: string;
  label: string;
  status: 'CONFIRMED' | 'MISSING' | 'UNKNOWN';
  note: string | null;
  evidenceIds: string[];
}

export interface NextAction {
  id: string;
  caseId: string;
  employeeName: string;
  action: string;
  ownerRole: string;
  ownerLabel: string;
  ownerName: string | null;
  dueDate: string;
  priority: Severity;
  linkedFindingIds: string[];
  draftMessage: string;
  draftOrigin: Origin;
}

export interface EvidenceItem {
  id: string;
  type: string;
  date: string;
  fromRole: string;
  toRole: string;
  title: string;
  body: string;
  inReplyTo: string | null;
}

export interface LlmTrace {
  at: string;
  agent: string;
  model: string;
  promptVersion: string;
  latencyMs: number;
  inputTokens: number | null;
  outputTokens: number | null;
  outcome: string;
  detail: string;
}

/** One extracted fact; its quote is verified verbatim against the evidence body (domain Fact). */
export interface Fact {
  evidenceId: string;
  factType: string;
  subject: string;
  value: string;
  sourceRole: string;
  date: string;
  quote: string;
  confidence: Confidence;
  origin: Origin;
}

/** GET /api/cases/{id}: the full cached analysis (domain CaseAnalysis). */
export interface CaseAnalysis {
  employee: {
    caseId: string;
    name: string;
    startDate: string;
    movement: string;
    project: string | null;
    manager: string | null;
    trackerStatus: string;
    lastUpdate: string;
  };
  facts: Fact[];
  findings: Finding[];
  conflicts: Conflict[];
  readiness: Readiness;
  access: AccessRecord[];
  checklist: ChecklistResult[];
  actions: NextAction[];
  evidence: EvidenceItem[];
  traces: LlmTrace[];
  risk: Severity;
  stale: boolean;
  blocked: boolean;
  aiMode: string;
  analyzedAt: string;
}

/** An evidence item with its body split around the cited quote. */
export interface EvidenceView {
  id: string;
  type: string;
  date: string;
  source: string;
  title: string;
  inReplyTo: string | null;
  quote: string | null;
  found: boolean;
  before: string;
  match: string;
  after: string;
}

export type DecisionType = 'ACCEPT' | 'OVERRIDE' | 'REQUEST_INFO';

export interface DecisionRequest {
  type: DecisionType;
  overrideLevel: string | null;
  reason: string;
  decidedBy: string;
}

export interface CoordinatorDecision {
  id: number;
  caseId: string;
  decisionType: DecisionType;
  decidedLevel: string | null;
  reason: string;
  decidedBy: string;
  decidedAt: string;
  aiSuggestedLevel: string;
  aiConfidence: Confidence;
  aiSnapshot: string;
  trackerStatusAtDecision: string;
}

export interface AuditEvent {
  id: number;
  at: string;
  actor: string;
  caseId: string | null;
  eventType: string;
  details: string;
}

/** Decisions (GET /api/cases/{id}/decisions) and audit entries (GET /api/cases/{id}/audit) for one case. */
export interface ReviewState {
  official: CoordinatorDecision | null;
  history: CoordinatorDecision[];
  audit: AuditEvent[];
}

export interface ActionGroup {
  ownerRole: string;
  ownerLabel: string;
  high: number;
  actions: { action: NextAction; caseRisk: Severity; project: string | null }[];
}

/** GET /api/overview?since= (#62 contract, not on main yet): pre-aggregated numbers for the PMO meeting view and Management. */
export interface OverviewActionLine {
  caseId: string;
  employee: string;
  title: string;
  ownerRole: string;
  dueDate: string;
  overdue: boolean;
  priority: Severity;
}

export interface Overview {
  asOf: string;
  since: string;
  totalCases: number;
  byLevel: Record<string, number>;
  byRisk: Record<Severity, number>;
  byProject: { project: string | null; cases: number; highRisk: number }[];
  byMovement: Record<string, number>;
  stale: string[];
  blocked: string[];
  missingReadinessDate: string[];
  awaitingDecision: string[];
  /** Fractions 0..1 of the 11 checklist items. */
  checklistCompletion: { overall: number; byCase: Record<string, number> };
  blockersByOwnerRole: { ownerRole: string; open: number; top: Omit<OverviewActionLine, 'ownerRole' | 'overdue'>[] }[];
  /** Due within 5 business days of asOf, overdue first. */
  upcomingActions: OverviewActionLine[];
  deltas: { newBlockers: number; resolvedBlockers: number; decisionsMade: number; inputsReceived: number };
  /** Latest 50, newest first. */
  activity: { at: string; kind: 'input' | 'decision' | 'analysis'; caseId: string | null; summary: string }[];
}

/* ---------- role inputs (#60): what a stakeholder tells the PMO from their dashboard ---------- */

/** Payload per input type (#60). The server checks that the caller's role may send the type and answers 400 otherwise. */
export interface RoleInputPayloads {
  ACCESS_CONFIRMED: { system: string };
  QUESTION: { text: string };
  BLOCKER_RESOLVED: { findingId: string };
  ROLE_CONFIRMED: { project: string; role: string };
  READINESS_VALIDATED: { level: string };
  KT_PLAN: { topics: string[] };
  START_CONFIRMED: { startDate: string; movement: string };
  INFO_MISSING: { field: string };
}
export type RoleInputType = keyof RoleInputPayloads;

/** Which role may send which input type: the same table the server enforces (#60). */
export const INPUT_TYPES_BY_ROLE: Record<Role, readonly RoleInputType[]> = {
  EMPLOYEE: ['ACCESS_CONFIRMED', 'QUESTION'],
  LINE_MANAGER: ['BLOCKER_RESOLVED', 'ROLE_CONFIRMED'],
  TECH_LEAD: ['READINESS_VALIDATED', 'KT_PLAN'],
  HR: ['START_CONFIRMED', 'INFO_MISSING'],
  PMO_COORDINATOR: [],
  MANAGEMENT: [],
};

/** POST /api/cases/{id}/inputs body. */
export interface RoleInputRequest<T extends RoleInputType = RoleInputType> {
  type: T;
  payload: RoleInputPayloads[T];
  note: string | null;
}

/** A stored input (role_input row). It also becomes evidence `EV-IN-<id>` on the case, re-analysed without the LLM. */
export interface RoleInput {
  id: number;
  caseId: string;
  /** The sender's role name as the server records it. */
  role: string;
  authorName: string;
  type: RoleInputType;
  payload: RoleInputPayloads[RoleInputType];
  note: string | null;
  evidenceId: string;
  createdAt: string;
  acknowledgedAt: string | null;
  acknowledgedBy: string | null;
}

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  me(): Observable<Me> {
    return this.http.get<Me>('/api/me');
  }

  /** #95: a masked CSRF token for a plain form POST (Log out); the raw cookie only works as a header. */
  csrf(): Observable<{ parameterName: string; token: string }> {
    return this.http.get<{ parameterName: string; token: string }>('/api/csrf');
  }

  /** TECH_LEAD: technical validation of readiness, recorded as evidence (not the final decision). */
  validate(caseId: string, level: string, note: string): Observable<CaseAnalysis> {
    return this.http.post<CaseAnalysis>(`/api/cases/${caseId}/technical-validations`, { level, note });
  }

  /** LINE_MANAGER: a note on a practical blocker. */
  addNote(caseId: string, text: string): Observable<CaseAnalysis> {
    return this.http.post<CaseAnalysis>(`/api/cases/${caseId}/notes`, { text });
  }

  meta(): Observable<Meta> {
    return this.http.get<Meta>('/api/meta');
  }

  dataQuality(): Observable<DataQuality> {
    return this.http.get<DataQuality>('/api/data-quality');
  }

  cases(): Observable<CaseSummary[]> {
    return this.http.get<CaseSummary[]>('/api/cases');
  }

  case(caseId: string): Observable<CaseAnalysis> {
    return this.http.get<CaseAnalysis>(`/api/cases/${encodeURIComponent(caseId)}`);
  }

  evidence(caseId: string, evidenceId: string, quote?: string | null): Observable<EvidenceView> {
    const params: Record<string, string> = quote ? { quote } : {};
    return this.http.get<EvidenceView>(
      `/api/cases/${encodeURIComponent(caseId)}/evidence/${encodeURIComponent(evidenceId)}`,
      { params },
    );
  }

  decisions(caseId: string): Observable<{ official: CoordinatorDecision | null; history: CoordinatorDecision[] }> {
    return this.http.get<{ official: CoordinatorDecision | null; history: CoordinatorDecision[] }>(`/api/cases/${encodeURIComponent(caseId)}/decisions`);
  }

  review(caseId: string): Observable<ReviewState> {
    const id = encodeURIComponent(caseId);
    return forkJoin({
      decisions: this.decisions(caseId).pipe(catchError(() => of({ official: null, history: [] as CoordinatorDecision[] }))),
      audit: this.http.get<AuditEvent[]>(`/api/cases/${id}/audit`).pipe(catchError(() => of([] as AuditEvent[]))),
    }).pipe(map(({ decisions, audit }) => ({ ...decisions, audit })));
  }

  /** Re-runs the pipeline for one case (audited as REANALYZED); returns the fresh analysis. */
  analyze(caseId: string): Observable<CaseAnalysis> {
    return this.http.post<CaseAnalysis>(`/api/cases/${encodeURIComponent(caseId)}/analyze`, null);
  }

  /** Errors with status 400 and a problem body { detail } when a review rule is broken. */
  decide(caseId: string, request: DecisionRequest): Observable<CoordinatorDecision> {
    return this.http.post<CoordinatorDecision>(`/api/cases/${encodeURIComponent(caseId)}/decisions`, request);
  }

  actions(): Observable<ActionGroup[]> {
    return this.http.get<ActionGroup[]>('/api/actions');
  }

  /** #62: since defaults (server side) to 7 days before the reference date. */
  overview(since?: string | null): Observable<Overview> {
    return this.http.get<Overview>('/api/overview', { params: since ? { since } : {} });
  }

  /** #60: the PMO inbox; open = not yet acknowledged. Newest first. */
  inputs(open = true): Observable<RoleInput[]> {
    return this.http.get<RoleInput[]>('/api/inputs', { params: { open } });
  }

  /** #60: PMO only; publishes input.acknowledged so every PMO window drops it. */
  acknowledge(inputId: number): Observable<RoleInput> {
    return this.http.post<RoleInput>(`/api/inputs/${inputId}/ack`, null);
  }

  audit(): Observable<AuditEvent[]> {
    return this.http.get<AuditEvent[]>('/api/audit');
  }


  /** A stakeholder's input (#60): becomes cited evidence and re-analyses the case. 400 + { detail } if the role may not send it. */
  submitInput<T extends RoleInputType>(caseId: string, request: RoleInputRequest<T>): Observable<RoleInput> {
    return this.http.post<RoleInput>(`/api/cases/${encodeURIComponent(caseId)}/inputs`, request);
  }
}

/** Badge for who produced a piece of text or data: shown next to every AI-assisted output (AI transparency). */
export const ORIGIN_BADGE: Record<Origin, { label: string; tone: 'ai' | 'rule' | 'human'; title: string }> = {
  LLM: { label: 'AI-drafted', tone: 'ai', title: 'Written by the language model and checked by code (citations, length, no credentials) before it is shown' },
  FIXTURE: { label: 'AI-extracted (offline fixture)', tone: 'ai', title: 'Pre-computed AI output that passed the same validator as live output' },
  FALLBACK: { label: 'Rule-based fallback', tone: 'rule', title: 'The AI output failed validation twice, so a deterministic template was used' },
  TRACKER: { label: 'From the tracker', tone: 'rule', title: 'Parsed by code from the PMO tracker row' },
  RULE: { label: 'Rule-based', tone: 'rule', title: 'Produced by deterministic rules and templates, no AI involved' },
  HUMAN: { label: 'Entered by a person', tone: 'rule', title: 'Recorded in the app by a logged-in person (e.g. the Technical Lead’s validation)' },
  HUMAN_INPUT: { label: 'Stakeholder input', tone: 'human', title: 'Entered by a stakeholder in their dashboard (#60) and stored as evidence; no AI involved' },
};

/** Sentence-case wording for severity, risk and confidence values. */
export const LEVEL_WORD: Record<Severity, string> = { HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' };
