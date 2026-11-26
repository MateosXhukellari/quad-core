import { Pipe, PipeTransform } from '@angular/core';

export interface Segment {
  text: string;
  /** Set when this segment is an inline citation such as [EV-03] or [TRK-ONB-005]. */
  ref?: string;
}

const CITATION = /\[([A-Z]+-[A-Z0-9-]+)\]/g;

/** Splits text into plain parts and inline evidence citations, so citations can be rendered as buttons. */
@Pipe({ name: 'cite' })
export class CitePipe implements PipeTransform {
  transform(text: string | null | undefined): Segment[] {
    if (!text) {
      return [];
    }
    const out: Segment[] = [];
    let last = 0;
    for (const m of text.matchAll(CITATION)) {
      if (m.index > last) {
        out.push({ text: text.slice(last, m.index) });
      }
      out.push({ text: m[1], ref: m[1] });
      last = m.index + m[0].length;
    }
    if (last < text.length) {
      out.push({ text: text.slice(last) });
    }
    return out;
  }
}

/** First "double-quoted" passage in a text: findings quote the evidence they are based on. */
export function firstQuote(text: string | null | undefined): string | null {
  const m = text?.match(/"([^"]{8,})"/);
  return m ? m[1] : null;
}
