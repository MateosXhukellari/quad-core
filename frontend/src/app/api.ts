import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Shapes returned by the Spring Boot API (al.hackathon.onboarding.web). Enum values are their Java names. */

export type Severity = 'LOW' | 'MEDIUM' | 'HIGH';
export type Confidence = 'LOW' | 'MEDIUM' | 'HIGH';

export interface Meta {
  aiMode: 'ONLINE' | 'OFFLINE';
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
export type Origin = 'LLM' | 'FIXTURE' | 'FALLBACK' | 'TRACKER' | 'RULE';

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

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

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
}

/** Human wording for an output's origin; shown next to every AI-assisted text. */
export const ORIGIN_LABEL: Record<Origin, string> = {
  LLM: 'AI (validated)',
  FIXTURE: 'AI fixture (offline)',
  FALLBACK: 'fallback (AI output rejected)',
  TRACKER: 'tracker',
  RULE: 'rule',
};
