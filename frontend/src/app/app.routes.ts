import { Routes } from '@angular/router';
import { ActionsBoard } from './actions/actions-board';
import { AuditLog } from './audit/audit-log';
import { CasePage } from './case-page/case-page';
import { Dashboard } from './dashboard/dashboard';

export const routes: Routes = [
  { path: '', component: Dashboard, title: 'Dashboard · Onboarding Readiness Copilot' },
  { path: 'cases/:id', component: CasePage, title: 'Case · Onboarding Readiness Copilot' },
  { path: 'actions', component: ActionsBoard, title: 'Next actions · Onboarding Readiness Copilot' },
  { path: 'audit', component: AuditLog, title: 'Audit log · Onboarding Readiness Copilot' },
  { path: '**', redirectTo: '' },
];
