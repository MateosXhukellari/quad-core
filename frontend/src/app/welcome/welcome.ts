import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import {
  LucideArrowRight,
  LucideBadgeCheck,
  LucideBriefcaseBusiness,
  LucideChartNoAxesCombined,
  LucideClipboardCheck,
  LucideFileSearch,
  LucideIdCard,
  LucideLock,
  LucideLogIn,
  LucideScale,
  LucideShieldCheck,
  LucideUserCheck,
  LucideUserRound,
  LucideUsers,
} from '@lucide/angular';
import { MetaStore } from '../meta.store';

/**
 * #93: the public front door. No case data and no credentials here; "Sign in" goes to /sign-in, which starts the
 * themed Keycloak login (or the local form in local mode). A logged-in visitor never sees this page: the server
 * redirects /welcome to /my-dashboard.
 */
@Component({
  selector: 'app-welcome',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    LucideArrowRight, LucideBadgeCheck, LucideBriefcaseBusiness, LucideChartNoAxesCombined, LucideClipboardCheck,
    LucideFileSearch, LucideIdCard, LucideLock, LucideLogIn, LucideScale, LucideShieldCheck, LucideUserCheck,
    LucideUserRound, LucideUsers,
  ],
  styleUrl: './welcome.css',
  template: `
    <a class="skip-link" href="#welcome-main">Skip to main content</a>
    <header class="w-top">
      <a class="w-brand" href="/welcome" aria-label="Onboarding Readiness Copilot, home">
        <svg class="w-mark" viewBox="0 0 24 24" aria-hidden="true">
          <rect x="2" y="15" width="5" height="6" rx="1" fill="currentColor" opacity=".45" />
          <rect x="9.5" y="9" width="5" height="12" rx="1" fill="currentColor" opacity=".7" />
          <rect x="17" y="3" width="5" height="18" rx="1" fill="currentColor" />
        </svg>
        <span>Readiness Copilot</span>
      </a>
      <a class="w-top-signin" href="/sign-in"><svg lucideLogIn [size]="18" aria-hidden="true"></svg>Sign in</a>
    </header>

    <main id="welcome-main" tabindex="-1">
      <!-- ===== hero ===== -->
      <section class="w-hero" aria-labelledby="w-title">
        <div class="w-hero-text rise">
          <p class="w-eyebrow">Onboarding &amp; knowledge transfer</p>
          <h1 id="w-title">Onboarding Readiness Copilot</h1>
          <p class="w-lead">See who is ready, what is blocked and why, with the evidence behind every answer.</p>
          <div class="w-cta">
            <a class="btn w-signin" href="/sign-in" data-testid="sign-in">
              Sign in <svg lucideArrowRight [size]="18" aria-hidden="true"></svg>
            </a>
            @if (store.meta(); as m) {
              <span class="mode-badge w-mode" [class.live]="m.aiOnline" data-testid="ai-mode">
                <span class="mode-dot" aria-hidden="true"></span>
                AI: {{ m.aiOnline ? 'Live · ' + m.aiModel : 'Offline · fixtures' }}
              </span>
            }
          </div>
          <p class="w-note"><svg lucideLock [size]="16" aria-hidden="true"></svg>
            You sign in on our Keycloak page. This app never sees or stores your password.</p>
        </div>

        <!-- product visual: a readiness ladder with one cited claim, decorative -->
        <figure class="w-visual rise rise-2" aria-hidden="true">
          <div class="w-card">
            <p class="w-card-name">Eva Stone <span>ONB-005</span></p>
            <ol class="w-ladder">
              <li class="on">Shadowing</li>
              <li class="on">Supported</li>
              <li class="on">Partly ready</li>
              <li class="on now">Ready with support</li>
              <li>Final ready</li>
            </ol>
            <p class="w-chip"><span class="w-ev">EV-03</span> “The Technical Lead classifies her as Ready with Support.”</p>
            <p class="w-human"><svg lucideUserCheck [size]="16"></svg> Awaiting the coordinator’s decision</p>
          </div>
        </figure>
      </section>

      <!-- ===== who it's for ===== -->
      <section class="w-section" aria-labelledby="w-roles">
        <h2 id="w-roles">One view for everyone involved</h2>
        <ul class="w-roles" role="list">
          @for (r of roles; track r.role; let i = $index) {
            <li class="w-role rise" [style.--i]="i">
              <span class="w-role-icon" aria-hidden="true">
                @switch (r.icon) {
                  @case ('employee') { <svg lucideUserRound [size]="22"></svg> }
                  @case ('hr') { <svg lucideIdCard [size]="22"></svg> }
                  @case ('pmo') { <svg lucideClipboardCheck [size]="22"></svg> }
                  @case ('tl') { <svg lucideBadgeCheck [size]="22"></svg> }
                  @case ('lm') { <svg lucideUsers [size]="22"></svg> }
                  @case ('mgmt') { <svg lucideChartNoAxesCombined [size]="22"></svg> }
                }
              </span>
              <h3>{{ r.role }}</h3>
              <p>{{ r.gets }}</p>
            </li>
          }
        </ul>
      </section>

      <!-- ===== how it works ===== -->
      <section class="w-section" aria-labelledby="w-how">
        <h2 id="w-how">How it works</h2>
        <ol class="w-steps">
          <li class="w-step"><span class="w-step-n" aria-hidden="true">1</span>
            <svg lucideFileSearch [size]="22" aria-hidden="true"></svg>
            <div><h3>Evidence in</h3><p>Tracker rows, emails and updates are read, and every fact keeps its source.</p></div></li>
          <li class="w-step"><span class="w-step-n" aria-hidden="true">2</span>
            <svg lucideScale [size]="22" aria-hidden="true"></svg>
            <div><h3>Gaps and conflicts found</h3><p>Rules and AI flag missing access, stale statuses and conflicting updates.</p></div></li>
          <li class="w-step"><span class="w-step-n" aria-hidden="true">3</span>
            <svg lucideUserCheck [size]="22" aria-hidden="true"></svg>
            <div><h3>A person decides</h3><p>The coordinator makes the call. The tracker is never changed automatically.</p></div></li>
        </ol>
      </section>

      <!-- ===== trust strip ===== -->
      <ul class="w-trust" role="list" aria-label="Good to know">
        <li><svg lucideBriefcaseBusiness [size]="18" aria-hidden="true"></svg> Fictional demo data</li>
        <li><svg lucideShieldCheck [size]="18" aria-hidden="true"></svg> Sign-in by Keycloak</li>
        <li><svg lucideFileSearch [size]="18" aria-hidden="true"></svg> Every AI answer cites its evidence</li>
      </ul>

      <!-- ===== demo hint: usernames only, never a password ===== -->
      <aside class="w-demo" aria-labelledby="w-demo-h">
        <h2 id="w-demo-h">Demo accounts</h2>
        <p>Sign in with one of these usernames. Your team shares the demo password separately.</p>
        <ul class="w-users" role="list">
          @for (u of demoUsers; track u.name) {
            <li><code>{{ u.name }}</code> <span>{{ u.role }}</span></li>
          }
        </ul>
      </aside>
    </main>

    <footer class="w-foot">Engineering Albania Student Hackathon 2026 · Team QuadCore · AI proposes, people decide.</footer>
  `,
})
export class Welcome {
  protected readonly store = inject(MetaStore);

  protected readonly roles = [
    { icon: 'employee', role: 'Employee', gets: 'My access, my KT topics and my next steps.' },
    { icon: 'hr', role: 'HR', gets: 'Start and movement details, and whether onboarding started correctly.' },
    { icon: 'pmo', role: 'PMO / Coordinator', gets: 'A live desk, the meeting view and the final decision.' },
    { icon: 'tl', role: 'Technical Lead', gets: 'A validation queue for technical readiness.' },
    { icon: 'lm', role: 'Line Manager', gets: 'My team’s practical blockers, at a glance.' },
    { icon: 'mgmt', role: 'Management', gets: 'Readiness, risk and delays across projects.' },
  ] as const;

  protected readonly demoUsers = [
    { name: 'coordinator', role: 'PMO Coordinator' },
    { name: 'techlead', role: 'Technical Lead' },
    { name: 'linemanager', role: 'Line Manager (Sara Neri)' },
    { name: 'hr', role: 'HR' },
    { name: 'management', role: 'Management' },
    { name: 'leo.marin', role: 'Employee · ONB-002' },
    { name: 'eva.stone', role: 'Employee · ONB-005' },
  ] as const;
}
