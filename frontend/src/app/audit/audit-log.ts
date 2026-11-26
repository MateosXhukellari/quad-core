import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, map, of, startWith } from 'rxjs';
import { Api, AuditEvent } from '../api';

type Load = { state: 'loading' } | { state: 'error' } | { state: 'ok'; events: AuditEvent[] };

/** Append-only audit log: decisions (with the AI suggestion they were made against) and re-analyses. */
@Component({
  selector: 'app-audit-log',
  imports: [RouterLink],
  template: `
    <h1>Audit log</h1>
    <p class="sub">Newest first, last 200 entries. Entries are never edited or deleted.</p>
    @switch (load().state) {
      @case ('loading') { <p class="status">Loading…</p> }
      @case ('error') { <p class="status error" role="alert">Could not load the audit log.</p> }
      @default {
        <table class="audit-table">
          <thead><tr><th>When (UTC)</th><th>Who</th><th>Case</th><th>Event</th><th>Details</th></tr></thead>
          <tbody>
            @for (e of events(); track e.id) {
              <tr>
                <td class="nowrap">{{ e.at.slice(0, 19).replace('T', ' ') }}</td>
                <td>{{ e.actor }}</td>
                <td>@if (e.caseId) { <a [routerLink]="['/cases', e.caseId]" fragment="decision">{{ e.caseId }}</a> }</td>
                <td><strong>{{ e.eventType }}</strong></td>
                <td>{{ e.details }}</td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="empty">No entries yet. Decisions you record on a case page appear here.</td></tr>
            }
          </tbody>
        </table>
      }
    }
  `,
})
export class AuditLog {
  protected readonly load = toSignal(
    inject(Api).audit().pipe(
      map((events): Load => ({ state: 'ok', events })),
      catchError(() => of<Load>({ state: 'error' })),
      startWith<Load>({ state: 'loading' }),
    ),
    { requireSync: true },
  );

  protected events(): AuditEvent[] {
    const l = this.load();
    return l.state === 'ok' ? l.events : [];
  }
}
