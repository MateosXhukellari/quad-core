import { Injectable, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Api, DataQuality, Meta } from './api';

/** Loaded once: AI mode, as-of date, data-quality report and the server's display labels for enum values. */
@Injectable({ providedIn: 'root' })
export class MetaStore {
  private readonly api = inject(Api);
  readonly meta = toSignal<Meta | undefined>(this.api.meta());
  /** Ingestion problems (#32), shown as a banner in the header. */
  readonly dataQuality = toSignal<DataQuality | undefined>(this.api.dataQuality());

  level(code: string | null | undefined): string {
    return this.lookup('readinessLevels', code);
  }

  role(code: string | null | undefined): string {
    return this.lookup('sourceRoles', code);
  }

  findingType(code: string | null | undefined): string {
    return this.lookup('findingTypes', code);
  }

  movement(code: string | null | undefined): string {
    return this.lookup('movementTypes', code);
  }

  /** Readiness levels in rank order, for the override drop-down. */
  levels(): { code: string; label: string }[] {
    const m = this.meta()?.readinessLevels ?? {};
    return Object.entries(m).map(([code, label]) => ({ code, label }));
  }

  private lookup(table: 'readinessLevels' | 'sourceRoles' | 'findingTypes' | 'movementTypes', code: string | null | undefined): string {
    if (!code) {
      return '';
    }
    return this.meta()?.[table][code] ?? code;
  }
}
