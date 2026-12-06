import { Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';

@Component({
  selector: 'ca-page-header',
  imports: [MatIconModule],
  template: `
    <header class="page-header">
      <div>
        <h1>{{ title() }}</h1>
        @if (subtitle()) {
          <p class="muted">{{ subtitle() }}</p>
        }
      </div>
      <div class="actions"><ng-content /></div>
    </header>
  `,
  styles: `
    .page-header { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; flex-wrap: wrap; margin-bottom: 20px; }
    h1 { margin: 0; font-size: 24px; font-weight: 650; letter-spacing: -0.01em; }
    p { margin: 4px 0 0; max-width: 820px; }
    .actions { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
  `,
})
export class PageHeader {
  readonly title = input.required<string>();
  readonly subtitle = input<string>();
}

@Component({
  selector: 'ca-stat',
  template: `
    <div class="card stat">
      <div class="label">{{ label() }}</div>
      <div class="value">{{ value() }}</div>
      @if (hint()) {
        <div class="hint muted">{{ hint() }}</div>
      }
    </div>
  `,
  styles: `
    .stat { padding: 16px 18px; min-height: 96px; }
    .label { font-size: 12px; text-transform: uppercase; letter-spacing: .06em; color: var(--text-secondary); }
    .value { font-size: 28px; font-weight: 650; margin-top: 6px; font-variant-numeric: tabular-nums; }
    .hint { font-size: 12px; margin-top: 4px; }
  `,
})
export class Stat {
  readonly label = input.required<string>();
  readonly value = input.required<string | number>();
  readonly hint = input<string>();
}

/** Status chip: colour plus a text label, never colour alone. */
@Component({
  selector: 'ca-status',
  template: `<span class="chip" [class]="'chip ' + tone()">{{ label() }}</span>`,
  styles: `
    .chip { display: inline-flex; align-items: center; gap: 6px; padding: 2px 10px; border-radius: 999px; font-size: 12px; font-weight: 600;
      border: 1px solid var(--border); white-space: nowrap; }
    .chip::before { content: ''; width: 7px; height: 7px; border-radius: 50%; background: currentColor; }
    .good { color: var(--status-good); } .warn { color: var(--status-warning); } .bad { color: var(--status-critical); }
    .info { color: var(--series-1); } .neutral { color: var(--text-secondary); }
  `,
})
export class StatusChip {
  readonly label = input.required<string>();
  readonly tone = computed(() => {
    const l = (this.label() ?? '').toUpperCase();
    if (['SUCCEEDED', 'UP', 'READY', 'AVAILABLE', 'APPROVED', 'SUCCESS', 'TRUE', 'CONFIGURED'].includes(l)) return 'good';
    if (['FAILED', 'DOWN', 'REJECTED', 'UNREACHABLE', 'FAILURE', 'CRITICAL', 'HIGH'].includes(l)) return 'bad';
    if (['RUNNING', 'PROCESSING', 'INDEXING', 'WAITING_APPROVAL', 'PENDING', 'PARTIAL', 'MEDIUM', 'EXPIRED', 'CANCELLED'].includes(l)) return 'warn';
    if (['UNKNOWN', 'LOW', 'SKIPPED', 'NONE'].includes(l)) return 'neutral';
    return 'info';
  });
}

@Component({
  selector: 'ca-loading',
  imports: [MatProgressBarModule],
  template: `@if (active()) { <mat-progress-bar mode="indeterminate" aria-label="Loading" /> }`,
})
export class Loading {
  readonly active = input<boolean>(true);
}

@Component({
  selector: 'ca-error',
  imports: [MatIconModule],
  template: `
    @if (message()) {
      <div class="error" role="alert"><mat-icon>error_outline</mat-icon><span>{{ message() }}</span></div>
    }
  `,
  styles: `
    .error { display: flex; gap: 10px; align-items: flex-start; padding: 12px 14px; border-radius: 10px; margin: 12px 0;
      background: color-mix(in srgb, var(--status-critical) 10%, transparent); color: var(--text-primary);
      border: 1px solid color-mix(in srgb, var(--status-critical) 40%, transparent); }
    mat-icon { color: var(--status-critical); flex: none; }
  `,
})
export class ErrorBanner {
  readonly message = input<string | null>(null);
}

@Component({
  selector: 'ca-empty',
  imports: [MatIconModule],
  template: `<div class="empty"><mat-icon>{{ icon() }}</mat-icon><div>{{ text() }}</div></div>`,
  styles: `.empty { text-align: center; padding: 32px; color: var(--text-secondary); } mat-icon { font-size: 36px; width: 36px; height: 36px; opacity: .6; }`,
})
export class Empty {
  readonly text = input.required<string>();
  readonly icon = input<string>('inbox');
}
