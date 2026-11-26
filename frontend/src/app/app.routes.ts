import { Routes } from '@angular/router';
import { CasePage } from './case-page/case-page';
import { Dashboard } from './dashboard/dashboard';

export const routes: Routes = [
  { path: '', component: Dashboard, title: 'Dashboard · Onboarding Readiness Copilot' },
  { path: 'cases/:id', component: CasePage, title: 'Case · Onboarding Readiness Copilot' },
  { path: '**', redirectTo: '' },
];
