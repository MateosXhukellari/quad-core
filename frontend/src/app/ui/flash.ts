import { Directive, ElementRef, effect, inject, input, untracked } from '@angular/core';

/**
 * Briefly highlights an element when the bound value changes after the first render, so items that change while you
 * watch catch the eye: `<li [appFlash]="item.updatedAt">`. With prefers-reduced-motion it shows a still outline for
 * the same time instead of a fade (styles.css, `.flash`).
 */
@Directive({ selector: '[appFlash]' })
export class Flash {
  readonly appFlash = input<unknown>();
  private readonly el = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private first = true;
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    effect(() => {
      this.appFlash();
      untracked(() => {
        if (this.first) {
          this.first = false;
          return;
        }
        this.el.classList.remove('flash');
        void this.el.offsetWidth; // restart the animation when changes come quickly
        this.el.classList.add('flash');
        clearTimeout(this.timer);
        this.timer = setTimeout(() => this.el.classList.remove('flash'), 1600);
      });
    });
  }
}
