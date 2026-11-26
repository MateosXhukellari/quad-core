import { Component, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MetaStore } from '../meta.store';

/**
 * Placeholder for a role's dashboard (#24). Each dashboard owner replaces it with their own component in app.routes.ts
 * (keep the path and the roleGuard). What the role may see and do: docs/spec/identity-access.md; at run time:
 * `store.me()` (role, caseId) and `store.can('<permission>')`.
 */
@Component({
  selector: 'app-role-dashboard',
  imports: [RouterLink],
  template: `
    <section class="section" aria-labelledby="rd-h">
      <h1 id="rd-h">{{ title() }}</h1>
      @if (store.me(); as me) {
        <p>Logged in as <strong>{{ me.displayName }}</strong> ({{ me.roleLabel }}).</p>
        @if (me.caseId) {
          <p><a class="btn" [routerLink]="['/cases', me.caseId]">Open my onboarding case ({{ me.caseId }})</a></p>
        } @else {
          <p><a class="btn" routerLink="/">Open the case list</a></p>
        }
        <p class="meta">This dashboard is being built. Permissions: {{ me.permissions.join(', ') }}</p>
      }
    </section>
  `,
})
export class RoleDashboard {
  /** From the route's data (withComponentInputBinding). */
  readonly title = input('Dashboard');
  protected readonly store = inject(MetaStore);
}
