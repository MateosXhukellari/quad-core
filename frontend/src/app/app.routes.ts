import { Routes } from '@angular/router';

/** Every page is its own lazy chunk, so the dashboard does not download the case page. */
export const routes: Routes = [
  { path: '', loadComponent: () => import('./dashboard/dashboard').then((m) => m.Dashboard), title: 'Dashboard · Onboarding Readiness Copilot' },
  { path: 'cases/:id', loadComponent: () => import('./case-page/case-page').then((m) => m.CasePage), title: 'Case · Onboarding Readiness Copilot' },
  { path: 'actions', loadComponent: () => import('./actions/actions-board').then((m) => m.ActionsBoard), title: 'Next actions · Onboarding Readiness Copilot' },
  { path: 'audit', loadComponent: () => import('./audit/audit-log').then((m) => m.AuditLog), title: 'Audit log · Onboarding Readiness Copilot' },
  { path: 'me', loadComponent: () => import('./employee/my-onboarding').then((m) => m.MyOnboarding), title: 'My onboarding · Onboarding Readiness Copilot' },
  { path: 'hr', loadComponent: () => import('./hr/hr-dashboard').then((m) => m.HrDashboard), title: 'Start and movement · Onboarding Readiness Copilot' },
  { path: 'team', loadComponent: () => import('./team/team-dashboard').then((m) => m.TeamDashboard), title: 'Your team · Onboarding Readiness Copilot' },
  { path: '**', redirectTo: '' },
];
