import { Routes } from '@angular/router';
import { Type } from '@angular/core';
import { roleGuard, toMyDashboard } from './role-dashboards/role.guard';

/** The placeholder a role dashboard shows until its owner's page replaces it (#24). */
const placeholder = (): Promise<Type<unknown>> => import('./role-dashboards/role-dashboard').then((m) => m.RoleDashboard);

/** Every page is its own lazy chunk, so the dashboard does not download the case page. */
export const routes: Routes = [
  { path: '', loadComponent: () => import('./dashboard/dashboard').then((m) => m.Dashboard), title: 'Dashboard · Onboarding Readiness Copilot' },
  { path: 'cases/:id', loadComponent: () => import('./case-page/case-page').then((m) => m.CasePage), title: 'Case · Onboarding Readiness Copilot' },
  { path: 'actions', loadComponent: () => import('./actions/actions-board').then((m) => m.ActionsBoard), title: 'Next actions · Onboarding Readiness Copilot' },
  { path: 'audit', loadComponent: () => import('./audit/audit-log').then((m) => m.AuditLog), title: 'Audit log · Onboarding Readiness Copilot' },
  // #24: one dashboard per role. Owners replace the placeholder component; keep the path and the guard.
  { path: 'my-dashboard', canActivate: [toMyDashboard], children: [] },
  ...([
    ['coordinator', 'PMO_COORDINATOR', 'PMO Coordinator dashboard', placeholder],
    ['tech-lead', 'TECH_LEAD', 'Technical Lead dashboard', placeholder],
    ['line-manager', 'LINE_MANAGER', 'Your team', () => import('./team/team-dashboard').then((m) => m.TeamDashboard)],
    ['hr', 'HR', 'Start and movement', () => import('./hr/hr-dashboard').then((m) => m.HrDashboard)],
    ['management', 'MANAGEMENT', 'Management dashboard', placeholder],
    ['employee', 'EMPLOYEE', 'My onboarding', () => import('./employee/my-onboarding').then((m) => m.MyOnboarding)],
  ] as const).map(([path, role, title, load]) => ({
    path: `dashboard/${path}`,
    canActivate: [roleGuard(role)],
    data: { title },
    loadComponent: load,
    title: `${title} · Onboarding Readiness Copilot`,
  })),
  { path: '**', redirectTo: '' },
];
