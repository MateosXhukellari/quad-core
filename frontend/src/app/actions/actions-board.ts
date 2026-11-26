import { DatePipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { LucideCopy, LucideUsers } from '@lucide/angular';
import { Api, LEVEL_WORD, NextAction } from '../api';
import { MetaStore, ToastStore } from '../meta.store';

/** Every proposed follow-up across all cases, grouped by the role that owns it: the coordinator's chase list. */
@Component({
  selector: 'app-actions-board',
  imports: [RouterLink, DatePipe, LucideCopy, LucideUsers],
  template: `
    <div class="page-head">
      <div>
        <h1>Next actions</h1>
        <p>Your chase list across all cases, grouped by who has to act. Drafts are never sent automatically: copy, check and send them yourself.</p>
      </div>
    </div>

    @if (actions.error()) {
      <div class="state state-error" role="alert">
        <h2>Can't load the actions</h2>
        <p>Can't reach the server on :8080. Is the backend running? Start it with <code>./mvnw spring-boot:run</code>, then retry.</p>
        <button type="button" class="btn" (click)="actions.reload()">Retry</button>
      </div>
    } @else if (!actions.hasValue()) {
      <div aria-busy="true" aria-label="Loading actions">
        <span class="skeleton skeleton-line" style="width: 50%"></span>
        <span class="skeleton skeleton-block"></span>
        <span class="skeleton skeleton-block"></span>
      </div>
    } @else if (!groups().length) {
      <div class="state">
        <h2>Nothing to chase</h2>
        <p>No case has an open follow-up. New actions appear here when the evidence shows a gap, a conflict or a blocker.</p>
        <a class="btn btn-secondary" routerLink="/">Go to the dashboard</a>
      </div>
    } @else {
      <nav class="chips owner-jump" aria-label="Jump to owner">
        @for (g of groups(); track g.ownerRole) {
          <a class="chip" routerLink="/actions" [fragment]="'owner-' + g.ownerRole">{{ g.ownerLabel }} <span class="chip-count">{{ g.actions.length }}</span></a>
        }
      </nav>
      @for (g of groups(); track g.ownerRole) {
        <section class="section owner-group" [id]="'owner-' + g.ownerRole" [attr.data-owner]="g.ownerRole" [attr.aria-labelledby]="'h-' + g.ownerRole">
          <div class="section-head">
            <div class="owner-head">
              <span class="owner-icon" aria-hidden="true"><svg lucideUsers [size]="20"></svg></span>
              <h2 [id]="'h-' + g.ownerRole">{{ g.ownerLabel }}</h2>
            </div>
            <p class="meta">{{ g.actions.length }} {{ g.actions.length === 1 ? 'action' : 'actions' }}@if (g.high) {, {{ g.high }} high priority}</p>
          </div>
          <div class="data-wrap">
            <table class="data-table actions-table">
              <thead>
                <tr><th scope="col">Priority</th><th scope="col">Due</th><th scope="col">Employee</th><th scope="col">Action</th><th scope="col"><span class="sr-only">Draft</span></th></tr>
              </thead>
              <tbody>
                <tr class="spacer" aria-hidden="true"><td colspan="5"></td></tr>
                @for (i of g.actions; track i.action.id) {
                  <tr>
                    <td><span class="badge" [class]="'sev-' + i.action.priority">{{ word[i.action.priority] }}</span></td>
                    <td class="nowrap"><time [attr.datetime]="i.action.dueDate">{{ i.action.dueDate | date: 'EEE d MMM' }}</time>
                      <span class="meta block" [class.missing]="i.due.overdue">{{ i.due.text }}</span></td>
                    <td>
                      <a [routerLink]="['/cases', i.action.caseId]" fragment="actions">{{ i.action.employeeName }}</a>
                      <span class="meta block"><span class="mono" translate="no">{{ i.action.caseId }}</span>@if (i.project) { {{ i.project }}}</span>
                    </td>
                    <td>{{ i.action.action }}
                      @if (i.action.ownerName) { <span class="meta block">Owner: {{ i.action.ownerName }}</span> }</td>
                    <td><button type="button" class="btn btn-secondary btn-sm" (click)="copy(i.action)"
                                [attr.aria-label]="'Copy draft to ' + g.ownerLabel + ' about ' + i.action.employeeName"><svg lucideCopy [size]="16"></svg> Copy draft</button></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        </section>
      }
    }
  `,
})
export class ActionsBoard {
  private readonly api = inject(Api);
  private readonly store = inject(MetaStore);
  private readonly toasts = inject(ToastStore);
  protected readonly word = LEVEL_WORD;

  protected readonly actions = rxResource({ stream: () => this.api.actions() });

  /** Server groups (by owner role) with each action's due text relative to the as-of date. */
  protected readonly groups = computed(() =>
    (this.actions.hasValue() ? this.actions.value() : []).map((g) => ({
      ...g,
      actions: g.actions.map((i) => ({ ...i, due: this.store.dueText(i.action.dueDate) })),
    })),
  );

  protected copy(a: NextAction): void {
    this.toasts.copy(a.draftMessage);
  }
}
