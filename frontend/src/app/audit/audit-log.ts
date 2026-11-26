import { DatePipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { LucideGavel, LucideRefreshCw } from '@lucide/angular';
import { Api } from '../api';
import { initials } from '../meta.store';

const EVENT: Record<string, { label: string; tone: string }> = {
  DECISION_ACCEPT: { label: 'Accepted suggestion', tone: 'tag-ok' },
  DECISION_OVERRIDE: { label: 'Overrode suggestion', tone: 'tag-warn' },
  DECISION_REQUEST_INFO: { label: 'Requested information', tone: 'tag-info' },
  REANALYZED: { label: 'Re-analysed', tone: '' },
};

/** Append-only audit log: decisions (with the AI suggestion they were made against) and re-analyses. */
@Component({
  selector: 'app-audit-log',
  imports: [RouterLink, DatePipe, LucideGavel, LucideRefreshCw],
  template: `
    <div class="page-head">
      <div>
        <h1>Audit log</h1>
        <p>Every decision and re-analysis, newest first (last 200). Entries are never edited or deleted.</p>
      </div>
    </div>

    @if (events.error()) {
      <div class="state state-error" role="alert">
        <h2>Can't load the audit log</h2>
        <p>Can't reach the server on :8080. Is the backend running? Start it with <code>./mvnw spring-boot:run</code>, then retry.</p>
        <button type="button" class="btn" (click)="events.reload()">Retry</button>
      </div>
    } @else if (!events.hasValue()) {
      <div aria-busy="true" aria-label="Loading the audit log">
        <span class="skeleton skeleton-line" style="width: 60%"></span>
        <span class="skeleton skeleton-block"></span>
      </div>
    } @else if (!rows().length) {
      <div class="state">
        <h2>No entries yet</h2>
        <p>Decisions you record on a case page appear here, with the AI suggestion they were made against.</p>
        <a class="btn btn-secondary" routerLink="/">Open a case from the dashboard</a>
      </div>
    } @else {
      <div class="data-wrap">
        <table class="data-table audit-table">
          <caption class="sr-only">Audit entries, newest first</caption>
          <thead><tr><th scope="col">When</th><th scope="col">Who</th><th scope="col">Case</th><th scope="col">Event</th><th scope="col">Details</th></tr></thead>
          <tbody>
            <tr class="spacer" aria-hidden="true"><td colspan="5"></td></tr>
            @for (e of rows(); track e.id) {
              <tr>
                <td class="nowrap"><time [attr.datetime]="e.at">{{ e.at | date: 'd MMM y, HH:mm' }}</time></td>
                <td><span class="who-sm"><span class="avatar avatar-sm" aria-hidden="true">{{ e.initials }}</span>{{ e.actor }}</span></td>
                <td class="nowrap">@if (e.caseId) { <a class="mono" [routerLink]="['/cases', e.caseId]" fragment="decision" translate="no">{{ e.caseId }}</a> }</td>
                <td class="nowrap"><span class="event"><span class="event-icon" aria-hidden="true">
                  @if (e.eventType === 'REANALYZED') {<svg lucideRefreshCw [size]="14"></svg>} @else {<svg lucideGavel [size]="14"></svg>}</span>
                  <span class="tag" [class]="e.tone">{{ e.label }}</span></span></td>
                <td>{{ e.details }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
  `,
})
export class AuditLog {
  private readonly api = inject(Api);
  protected readonly events = rxResource({ stream: () => this.api.audit() });
  protected readonly rows = computed(() =>
    (this.events.hasValue() ? this.events.value() : []).map((e) => ({ ...e, initials: initials(e.actor), ...(EVENT[e.eventType] ?? { label: e.eventType, tone: '' }) })),
  );
}
