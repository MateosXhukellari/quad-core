import { Component, computed, input, output } from '@angular/core';
import { Params, RouterLink } from '@angular/router';
import { LucideArrowRight, LucideCircleCheck } from '@lucide/angular';
import { Severity } from '../api';
import { Flash } from './flash';

/** One headline item: a link to where the user acts, plus one line of why it matters now. */
export interface NeedItem {
  /** Stable id (finding, action or input id); also re-triggers the highlight when `changedAt` changes. */
  id: string;
  title: string;
  why: string;
  link: string | readonly unknown[];
  queryParams?: Params;
  fragment?: string;
  /** Urgency, shown as a word and a shape; omit for neutral items. */
  severity?: Severity;
  /** Set when the item changed (e.g. from a live event) to highlight it briefly. */
  changedAt?: string | number;
}

const WORD: Record<Severity, string> = { HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' };

/**
 * The top strip of every role dashboard (5-second rule): up to three headline items and a count, so the role's main
 * question is answered without scrolling. Has loading, empty ("nothing needs you, and why") and error-with-retry states.
 */
@Component({
  selector: 'app-needs-you-now',
  imports: [RouterLink, Flash, LucideArrowRight, LucideCircleCheck],
  template: `
    <section class="needs card" [attr.aria-labelledby]="headingId" [attr.aria-busy]="loading() || null">
      <div class="needs-head">
        <h2 [id]="headingId">{{ heading() }}</h2>
        @if (!loading() && !error() && count() > 0) {
          <span class="count-pill num" data-testid="needs-count">{{ count() }} {{ count() === 1 ? 'item' : 'items' }}</span>
        }
        @if (moreLink() && count() > shown().length && !loading()) {
          <a class="needs-more" [routerLink]="moreLink()" [queryParams]="moreParams()">
            See all {{ count() }} <svg lucideArrowRight [size]="16" aria-hidden="true"></svg>
          </a>
        }
      </div>

      @if (loading()) {
        <ul class="needs-list" aria-hidden="true">
          @for (i of [0, 1, 2]; track i) {
            <li class="need need-skel"><span class="skeleton skeleton-line" style="width: 60%"></span><span class="skeleton skeleton-line" style="width: 85%"></span></li>
          }
        </ul>
        <span class="sr-only">Loading what needs you…</span>
      } @else if (error()) {
        <div class="needs-state" role="alert">
          <p>{{ error() }}</p>
          <button type="button" class="btn btn-secondary btn-sm" (click)="retry.emit()">Retry</button>
        </div>
      } @else if (!shown().length) {
        <p class="needs-state needs-empty">
          <svg lucideCircleCheck [size]="20" aria-hidden="true"></svg>
          <span>{{ emptyText() }}</span>
        </p>
      } @else {
        <ol class="needs-list">
          @for (n of shown(); track n.id) {
            <li class="need" [appFlash]="n.changedAt" [attr.data-need]="n.id">
              <a class="need-link" [routerLink]="n.link" [queryParams]="n.queryParams" [fragment]="n.fragment">
                <span class="need-title">
                  @if (n.severity) { <span class="badge" [class]="'badge sev-' + n.severity">{{ word[n.severity] }}</span> }
                  {{ n.title }}
                </span>
                <span class="need-why">{{ n.why }}</span>
              </a>
            </li>
          }
        </ol>
      }
    </section>
  `,
})
export class NeedsYouNow {
  private static next = 0;
  protected readonly headingId = `needs-h-${++NeedsYouNow.next}`;
  protected readonly word = WORD;

  readonly items = input<readonly NeedItem[]>([]);
  /** The full count when `items` is already cut down; defaults to items.length. */
  readonly total = input<number | null>(null);
  readonly heading = input('Needs you now');
  /** Says why there is nothing, e.g. "All of your accounts work and your KT plan is on track." */
  readonly emptyText = input('Nothing needs you right now.');
  /** Where "See all" goes when there are more than three. */
  readonly moreLink = input<string | readonly unknown[] | null>(null);
  readonly moreParams = input<Params | null>(null);
  readonly loading = input(false);
  /** Shown with a Retry button instead of the list. */
  readonly error = input<string | null>(null);
  readonly retry = output<void>();

  protected readonly shown = computed(() => this.items().slice(0, 3));
  protected readonly count = computed(() => this.total() ?? this.items().length);
}
