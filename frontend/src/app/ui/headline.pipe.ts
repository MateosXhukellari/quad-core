import { Pipe, PipeTransform } from '@angular/core';
import { headline } from '../meta.store';

/** A next action as a ≤ 60-character headline (#100 Part 2); the full sentence stays on the case page. */
@Pipe({ name: 'headline' })
export class HeadlinePipe implements PipeTransform {
  transform(text: string | null | undefined): string {
    return text ? headline(text) : '';
  }
}
