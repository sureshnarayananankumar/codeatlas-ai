import { TestBed } from '@angular/core/testing';
import { renderMarkdown } from './markdown';
import { BarChart, LineChart, compact } from './charts';
import { StatusChip } from './ui';

describe('renderMarkdown', () => {
  it('escapes HTML so model output cannot inject markup', () => {
    const html = renderMarkdown('<img src=x onerror=alert(1)> **bold** <script>x</script>');
    expect(html).not.toContain('<img');
    expect(html).not.toContain('<script>');
    expect(html).toContain('&lt;img');
    expect(html).toContain('<strong>bold</strong>');
  });

  it('renders lists, code fences and citation markers', () => {
    const html = renderMarkdown('- one [1]\n- two\n\n```java\nint x = 1 < 2;\n```');
    expect(html).toContain('<ul><li>one <sup class="cite">[1]</sup></li><li>two</li></ul>');
    expect(html).toContain('<pre class="code"><code>int x = 1 &lt; 2;\n</code></pre>');
  });
});

describe('charts', () => {
  it('formats compact numbers', () => {
    expect(compact(1500)).toBe('1.5k');
    expect(compact(2_000_000)).toBe('2M');
    expect(compact(12)).toBe('12');
  });

  it('bar chart scales to the max value and keeps entity colour slots', async () => {
    const f = TestBed.createComponent(BarChart);
    f.componentRef.setInput('data', [{ label: 'gemini', value: 10, slot: 1 }, { label: 'openai', value: 5, slot: 3 }]);
    await f.whenStable();
    const bars = (f.nativeElement as HTMLElement).querySelectorAll<HTMLElement>('.bar');
    expect(bars.length).toBe(2);
    expect(bars[0].style.width).toBe('100%');
    expect(bars[1].style.width).toBe('50%');
    expect(bars[1].style.background).toContain('--series-3');
  });

  it('line chart maps points into the plot area', () => {
    const f = TestBed.createComponent(LineChart);
    f.componentRef.setInput('data', [{ x: '2026-12-01', y: 0 }, { x: '2026-12-02', y: 50 }, { x: '2026-12-03', y: 100 }]);
    const pts = f.componentInstance.points();
    expect(pts.length).toBe(3);
    expect(pts[0].cy).toBeGreaterThan(pts[2].cy);
    expect(pts[0].cx).toBeLessThan(pts[2].cx);
  });
});

describe('StatusChip', () => {
  it('maps statuses to tones and always shows the text label', async () => {
    const f = TestBed.createComponent(StatusChip);
    f.componentRef.setInput('label', 'FAILED');
    await f.whenStable();
    expect(f.componentInstance.tone()).toBe('bad');
    expect((f.nativeElement as HTMLElement).textContent).toContain('FAILED');
    f.componentRef.setInput('label', 'SUCCEEDED');
    expect(f.componentInstance.tone()).toBe('good');
  });
});
