import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { Api, Role } from '../api';

/** Route for each role's dashboard (#24). Dashboard owners replace the placeholder component behind their path. */
export const DASHBOARD_PATH: Record<Role, string> = {
  PMO_COORDINATOR: 'dashboard/coordinator',
  TECH_LEAD: 'dashboard/tech-lead',
  LINE_MANAGER: 'dashboard/line-manager',
  HR: 'dashboard/hr',
  MANAGEMENT: 'dashboard/management',
  EMPLOYEE: 'dashboard/employee',
};

/**
 * Only these roles may open the route; anyone else goes to their own dashboard. This only keeps the UI tidy: the API
 * enforces the same rules (403), so a guard is never the security boundary.
 */
export function roleGuard(...allowed: Role[]): CanActivateFn {
  return () => {
    const router = inject(Router);
    return inject(Api)
      .me()
      .pipe(map((me) => (me.roles.some((r) => allowed.includes(r)) ? true : router.parseUrl(me.role ? '/' + DASHBOARD_PATH[me.role] : '/'))));
  };
}

/** `/my-dashboard`: sends the logged-in person to the dashboard of their role. */
export const toMyDashboard: CanActivateFn = () => {
  const router = inject(Router);
  return inject(Api)
    .me()
    .pipe(map((me) => router.parseUrl(me.role ? '/' + DASHBOARD_PATH[me.role] : '/')));
};
