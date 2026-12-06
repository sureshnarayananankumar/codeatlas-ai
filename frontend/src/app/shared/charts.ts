import { Component, computed, input, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';

export interface BarDatum {
  label: string;
  value: number;
  /** categorical slot (1-8) - follows the entity, not the rank */
  slot?: number;
  note?: string;
}

/**
 * Horizontal bar chart: thin bars, rounded data end, values in text ink, hover tooltip.
 * Every bar is also labelled, so identity never depends on colour.
 */
@Component({
  selector: 'ca-bar-chart',
  template: `
    <figure class="bars" [attr.aria-label]="title()">
      @if (title()) { <figcaption>{{ title() }}</figcaption> }
      @for (d of data(); track d.label) {
        <div class="row" (mouseenter)="hover.set(d)" (mouseleave)="hover.set(null)" [title]="d.label + ': ' + format(d.value) + (d.note ? ' - ' + d.note : '')">
          <span class="label">{{ d.label }}</span>
          <span class="track">
            <span class="bar" [style.width.%]="max() ? (d.value / max()) * 100 : 0" [style.background]="'var(--series-' + (d.slot ?? 1) + ')'"></span>
          </span>
          <span class="value">{{ format(d.value) }}</span>
        </div>
      } @empty {
        <div class="muted">No data yet</div>
      }
      @if (hover(); as h) {
        <div class="tip" role="status">{{ h.label }}: <strong>{{ format(h.value) }}</strong>{{ h.note ? ' · ' + h.note : '' }}</div>
      }
    </figure>
  `,
  styles: `
    figure { margin: 0; }
    figcaption { font-weight: 600; margin-bottom: 10px; }
    .row { display: grid; grid-template-columns: minmax(90px, 32%) 1fr 72px; align-items: center; gap: 10px; padding: 5px 0; }
    .label { font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .track { height: 12px; background: var(--grid); border-radius: 0 4px 4px 0; }
    .bar { display: block; height: 12px; border-radius: 0 4px 4px 0; min-width: 2px; transition: width .3s; }
    .value { text-align: right; font-size: 13px; font-variant-numeric: tabular-nums; color: var(--text-primary); }
    .row:hover .bar { filter: brightness(1.1); }
    .tip { margin-top: 8px; font-size: 12px; color: var(--text-secondary); }
  `,
})
export class BarChart {
  readonly data = input<BarDatum[]>([]);
  readonly title = input<string>('');
  readonly decimals = input<number>(0);
  readonly prefix = input<string>('');
  readonly hover = signal<BarDatum | null>(null);
  readonly max = computed(() => Math.max(0, ...this.data().map((d) => d.value)));

  format(v: number): string {
    return this.prefix() + v.toLocaleString(undefined, { maximumFractionDigits: this.decimals(), minimumFractionDigits: this.decimals() });
  }
}

export interface Point {
  x: string;
  y: number;
}

/** Single-series line chart over categorical x (dates) with crosshair + tooltip on hover. */
@Component({
  selector: 'ca-line-chart',
  imports: [DecimalPipe],
  template: `
    <figure [attr.aria-label]="title()">
      @if (title()) { <figcaption>{{ title() }}</figcaption> }
      <svg [attr.viewBox]="'0 0 ' + W + ' ' + H" preserveAspectRatio="none" class="plot" (mousemove)="move($event)" (mouseleave)="idx.set(-1)" role="img">
        @for (g of gridY(); track g.y) {
          <line [attr.x1]="P" [attr.x2]="W - 8" [attr.y1]="g.y" [attr.y2]="g.y" class="grid" />
          <text [attr.x]="P - 6" [attr.y]="g.y + 4" class="axis" text-anchor="end">{{ g.label }}</text>
        }
        <path [attr.d]="area()" class="area" />
        <path [attr.d]="path()" class="line" />
        @if (idx() >= 0 && points()[idx()]; as p) {
          <line [attr.x1]="p.cx" [attr.x2]="p.cx" [attr.y1]="8" [attr.y2]="H - 22" class="cross" />
          <circle [attr.cx]="p.cx" [attr.cy]="p.cy" r="4.5" class="dot" />
        }
        @for (t of ticks(); track t.x) {
          <text [attr.x]="t.x" [attr.y]="H - 6" class="axis" text-anchor="middle">{{ t.label }}</text>
        }
      </svg>
      <div class="tip">
        @if (idx() >= 0 && data()[idx()]; as d) {
          {{ d.x }} · <strong>{{ d.y | number: '1.0-' + decimals() }}</strong> {{ unit() }}
        } @else {
          <span class="muted">Hover the chart for daily values</span>
        }
      </div>
    </figure>
  `,
  styles: `
    figure { margin: 0; }
    figcaption { font-weight: 600; margin-bottom: 6px; }
    .plot { width: 100%; height: 200px; display: block; }
    .grid { stroke: var(--grid); stroke-width: 1; }
    .axis { fill: var(--text-secondary); font-size: 10px; }
    .line { fill: none; stroke: var(--series-1); stroke-width: 2; vector-effect: non-scaling-stroke; }
    .area { fill: color-mix(in srgb, var(--series-1) 12%, transparent); }
    .cross { stroke: var(--text-secondary); stroke-dasharray: 3 3; vector-effect: non-scaling-stroke; }
    .dot { fill: var(--series-1); stroke: var(--surface-1); stroke-width: 2; }
    .tip { font-size: 12px; min-height: 18px; margin-top: 4px; }
  `,
})
export class LineChart {
  readonly data = input<Point[]>([]);
  readonly title = input<string>('');
  readonly unit = input<string>('');
  readonly decimals = input<number>(0);
  readonly idx = signal(-1);
  readonly W = 640;
  readonly H = 200;
  readonly P = 44;

  private readonly maxY = computed(() => {
    const m = Math.max(0, ...this.data().map((d) => d.y));
    if (m === 0) return 1;
    const mag = Math.pow(10, Math.floor(Math.log10(m)));
    return Math.ceil(m / mag) * mag;
  });

  readonly points = computed(() => {
    const d = this.data();
    const n = Math.max(1, d.length - 1);
    return d.map((p, i) => ({
      cx: this.P + (i / n) * (this.W - this.P - 8),
      cy: this.H - 22 - (p.y / this.maxY()) * (this.H - 30),
    }));
  });

  readonly path = computed(() => this.points().map((p, i) => `${i ? 'L' : 'M'}${p.cx.toFixed(1)},${p.cy.toFixed(1)}`).join(' '));
  readonly area = computed(() => {
    const pts = this.points();
    if (!pts.length) return '';
    return `${this.path()} L${pts[pts.length - 1].cx},${this.H - 22} L${pts[0].cx},${this.H - 22} Z`;
  });
  readonly gridY = computed(() =>
    [0, 0.5, 1].map((f) => ({ y: this.H - 22 - f * (this.H - 30), label: compact(this.maxY() * f) })),
  );
  readonly ticks = computed(() => {
    const d = this.data();
    const pts = this.points();
    const step = Math.max(1, Math.ceil(d.length / 6));
    return d.map((p, i) => ({ x: pts[i]?.cx ?? 0, label: p.x.slice(5), i })).filter((t) => t.i % step === 0);
  });

  move(ev: MouseEvent): void {
    const svg = ev.currentTarget as SVGSVGElement;
    const rect = svg.getBoundingClientRect();
    const x = ((ev.clientX - rect.left) / rect.width) * this.W;
    const pts = this.points();
    let best = -1;
    let dist = Infinity;
    pts.forEach((p, i) => {
      const dd = Math.abs(p.cx - x);
      if (dd < dist) {
        dist = dd;
        best = i;
      }
    });
    this.idx.set(best);
  }
}

export function compact(v: number): string {
  if (v >= 1e6) return (v / 1e6).toFixed(1).replace(/\.0$/, '') + 'M';
  if (v >= 1e3) return (v / 1e3).toFixed(1).replace(/\.0$/, '') + 'k';
  return Number.isInteger(v) ? String(v) : v.toFixed(2);
}
