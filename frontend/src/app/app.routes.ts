import { Routes } from '@angular/router';
import { roleGuard, toMyDashboard } from './role-dashboards/role.guard';

/** Every page is its own lazy chunk, so the dashboard does not download the case page. */
export const routes: Routes = [
  { path: '', loadComponent: () => import('./dashboard/dashboard').then((m) => m.Dashboard), title: 'Dashboard · Onboarding Readiness Copilot' },
  { path: 'cases/:id', loadComponent: () => import('./case-page/case-page').then((m) => m.CasePage), title: 'Case · Onboarding Readiness Copilot' },
  { path: 'actions', loadComponent: () => import('./actions/actions-board').then((m) => m.ActionsBoard), title: 'Next actions · Onboarding Readiness Copilot' },
  { path: 'audit', loadComponent: () => import('./audit/audit-log').then((m) => m.AuditLog), title: 'Audit log · Onboarding Readiness Copilot' },
  // #24: one dashboard per role. Owners replace the placeholder component; keep the path and the guard.
  { path: 'my-dashboard', canActivate: [toMyDashboard], children: [] },
  {
    path: 'dashboard/coordinator',
    canActivate: [roleGuard('PMO_COORDINATOR')],
    loadComponent: () => import('./role-dashboards/coordinator/coordinator').then((m) => m.Coordinator),
    title: 'Coordinator desk · Onboarding Readiness Copilot',
  },
  {
    path: 'dashboard/coordinator/meeting',
    canActivate: [roleGuard('PMO_COORDINATOR')],
    loadComponent: () => import('./role-dashboards/coordinator/meeting').then((m) => m.Meeting),
    title: 'Status meeting · Onboarding Readiness Copilot',
  },
  ...([
    ['line-manager', 'LINE_MANAGER', 'Line Manager dashboard'],
    ['hr', 'HR', 'HR dashboard'],
    ['employee', 'EMPLOYEE', 'My onboarding'],
  ] as const).map(([path, role, title]) => ({
    path: `dashboard/${path}`,
    canActivate: [roleGuard(role)],
    data: { title },
    loadComponent: () => import('./role-dashboards/role-dashboard').then((m) => m.RoleDashboard),
    title: `${title} · Onboarding Readiness Copilot`,
  })),
  {
    path: 'dashboard/tech-lead',
    canActivate: [roleGuard('TECH_LEAD')],
    loadComponent: () => import('./role-dashboards/tech-lead/tech-lead').then((m) => m.TechLead),
    title: 'Technical validation · Onboarding Readiness Copilot',
  },
  {
    path: 'dashboard/management',
    canActivate: [roleGuard('MANAGEMENT')],
    loadComponent: () => import('./role-dashboards/management/management').then((m) => m.Management),
    title: 'Onboarding readiness · Onboarding Readiness Copilot',
  },
  { path: '**', redirectTo: '' },
];
