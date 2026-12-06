import { Component, computed, input } from '@angular/core';

/**
 * Renders a safe subset of Markdown produced by models (headings, bold, italics, inline code, code fences,
 * lists, [n] citation markers). Input is HTML-escaped first, so model output can never inject markup.
 */
export function renderMarkdown(src: string | null | undefined): string {
  if (!src) return '';
  const esc = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  const blocks = src.split(/```/);
  return blocks
    .map((block, i) => {
      if (i % 2 === 1) {
        const body = block.replace(/^[a-zA-Z0-9]*\n/, '');
        return `<pre class="code"><code>${esc(body)}</code></pre>`;
      }
      const lines = esc(block).split('\n');
      const out: string[] = [];
      let list: 'ul' | 'ol' | null = null;
      const close = () => {
        if (list) out.push(`</${list}>`);
        list = null;
      };
      for (const raw of lines) {
        let line = raw
          .replace(/`([^`]+)`/g, '<code>$1</code>')
          .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
          .replace(/(^|[^*])\*([^*\s][^*]*)\*/g, '$1<em>$2</em>')
          .replace(/\[(\d{1,3})\]/g, '<sup class="cite">[$1]</sup>');
        const h = /^(#{1,4})\s+(.*)$/.exec(line);
        const ul = /^\s*[-*]\s+(.*)$/.exec(line);
        const ol = /^\s*\d+[.)]\s+(.*)$/.exec(line);
        if (h) {
          close();
          out.push(`<h${h[1].length + 2}>${h[2]}</h${h[1].length + 2}>`);
        } else if (ul) {
          if (list !== 'ul') {
            close();
            out.push('<ul>');
            list = 'ul';
          }
          out.push(`<li>${ul[1]}</li>`);
        } else if (ol) {
          if (list !== 'ol') {
            close();
            out.push('<ol>');
            list = 'ol';
          }
          out.push(`<li>${ol[1]}</li>`);
        } else if (line.trim() === '') {
          close();
        } else {
          close();
          out.push(`<p>${line}</p>`);
        }
      }
      close();
      return out.join('');
    })
    .join('');
}

@Component({
  selector: 'ca-markdown',
  template: `<div class="md" [innerHTML]="html()"></div>`,
  styles: `
    .md :is(p, ul, ol) { margin: 0 0 8px; line-height: 1.55; }
    .md h3, .md h4, .md h5, .md h6 { margin: 12px 0 6px; font-size: 15px; }
    .md code { font-family: var(--mono); font-size: 12.5px; background: var(--surface-2); padding: 1px 5px; border-radius: 4px; }
    .md pre.code { background: var(--surface-2); padding: 12px; border-radius: 8px; overflow: auto; }
    .md pre.code code { background: none; padding: 0; }
    .md sup.cite { color: var(--series-1); font-weight: 600; }
  `,
})
export class Markdown {
  readonly text = input<string | null | undefined>('');
  readonly html = computed(() => renderMarkdown(this.text()));
}
