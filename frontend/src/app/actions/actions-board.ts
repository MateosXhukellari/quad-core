import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, map, of, startWith } from 'rxjs';
import { ActionGroup, Api, NextAction } from '../api';

type Load = { state: 'loading' } | { state: 'error' } | { state: 'ok'; groups: ActionGroup[] };

/** Every proposed follow-up across all cases, grouped by the role that owns it: the coordinator's chase list. */
@Component({
  selector: 'app-actions-board',
  imports: [RouterLink],
  template: `
    <h1>Next actions by owner</h1>
    <p class="sub">Proposed by the copilot. Drafts are never sent automatically: copy, check and send them yourself.</p>
    @switch (load().state) {
      @case ('loading') { <p class="status">Loading…</p> }
      @case ('error') { <p class="status error" role="alert">Could not load the actions.</p> }
      @default {
        @if (groups(); as gs) {
          <nav class="jump" aria-label="Owners">
            @for (g of gs; track g.ownerRole) { <a routerLink="/actions" [fragment]="'owner-' + g.ownerRole">{{ g.ownerLabel }} ({{ g.actions.length }})</a> }
          </nav>
          @for (g of gs; track g.ownerRole) {
            <section class="owner-group" [id]="'owner-' + g.ownerRole" [attr.data-owner]="g.ownerRole">
              <h2>{{ g.ownerLabel }} <span class="sub">{{ g.actions.length }} action(s), {{ g.high }} high priority</span></h2>
              <table class="actions-table">
                <thead>
                  <tr><th>Priority</th><th>Due</th><th>Employee</th><th>Action</th><th>Owner name</th><th>Draft</th></tr>
                </thead>
                <tbody>
                  @for (i of g.actions; track i.action.id) {
                    <tr>
                      <td><span class="badge" [class]="'sev-' + i.action.priority">{{ i.action.priority }}</span></td>
                      <td class="nowrap">{{ i.action.dueDate }}</td>
                      <td>
                        <a [routerLink]="['/cases', i.action.caseId]" fragment="actions">{{ i.action.employeeName }}</a>
                        <div class="sub">{{ i.action.caseId }}@if (i.project) { · {{ i.project }} }</div>
                      </td>
                      <td>{{ i.action.action }}</td>
                      <td>@if (i.action.ownerName) { {{ i.action.ownerName }} } @else { <span class="missing">unknown</span> }</td>
                      <td><button type="button" class="secondary" (click)="copy(i.action)">{{ copied() === i.action.id ? '✔ Copied' : 'Copy' }}</button></td>
                    </tr>
                  }
                </tbody>
              </table>
            </section>
          }
        }
      }
    }
  `,
})
export class ActionsBoard {
  protected readonly load = toSignal(
    inject(Api).actions().pipe(
      map((groups): Load => ({ state: 'ok', groups })),
      catchError(() => of<Load>({ state: 'error' })),
      startWith<Load>({ state: 'loading' }),
    ),
    { requireSync: true },
  );

  protected readonly copied = signal<string | null>(null);

  protected groups(): ActionGroup[] | null {
    const l = this.load();
    return l.state === 'ok' ? l.groups : null;
  }

  protected async copy(a: NextAction): Promise<void> {
    await navigator.clipboard.writeText(a.draftMessage);
    this.copied.set(a.id);
    setTimeout(() => this.copied.update((c) => (c === a.id ? null : c)), 2500);
  }
}
