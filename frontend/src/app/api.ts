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
}
