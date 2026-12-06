import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSelectModule } from '@angular/material/select';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ApiService } from '../core/api.service';
import { Markdown } from '../shared/markdown';
import { Empty, ErrorBanner, PageHeader } from '../shared/ui';

interface Msg {
  role: 'user' | 'assistant';
  content: string;
  citations?: any[];
  provider?: string;
  model?: string;
  inputTokens?: number;
  outputTokens?: number;
  latencyMs?: number;
  streaming?: boolean;
}

@Component({
  selector: 'ca-workspace',
  imports: [DatePipe, DecimalPipe, FormsModule, MatButtonModule, MatIconModule, MatSlideToggleModule, MatSelectModule, MatFormFieldModule, MatInputModule,
    MatTooltipModule, Markdown, PageHeader, ErrorBanner, Empty],
  template: `
    <ca-page-header title="AI workspace" subtitle="Streaming conversations through the model gateway. Turn on grounding to answer from your documents with citations." />
    <div class="layout">
      <aside class="panel side">
        <button mat-flat-button class="full" (click)="newConversation()"><mat-icon>add</mat-icon> New conversation</button>
        <div class="list">
          @for (c of conversations(); track c.id) {
            <div class="conv" [class.active]="c.id === active()?.id" (click)="open(c)">
              <div class="title">{{ c.title }}</div>
              <div class="muted small">{{ c.updatedAt | date: 'short' }} @if (c.useRag) { · grounded }</div>
              <button mat-icon-button class="del" (click)="remove(c, $event)" aria-label="Delete conversation"><mat-icon>delete</mat-icon></button>
            </div>
          } @empty {
            <p class="muted small">No conversations yet.</p>
          }
        </div>
      </aside>
      <section class="panel chat">
        <div class="controls row">
          <mat-slide-toggle [(ngModel)]="useRag">Ground answers in documents (RAG)</mat-slide-toggle>
          <span class="spacer"></span>
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="provider">
            <mat-label>Provider</mat-label>
            <mat-select [(ngModel)]="provider">
              <mat-option value="">Automatic (priority + fallback)</mat-option>
              @for (p of providers(); track p) { <mat-option [value]="p">{{ p }}</mat-option> }
            </mat-select>
          </mat-form-field>
        </div>
        <div class="messages" #scroller>
          @for (m of messages(); track $index) {
            <div class="msg" [class.user]="m.role === 'user'">
              <div class="bubble">
                @if (m.role === 'assistant') { <ca-markdown [text]="m.content || (m.streaming ? '…' : '')" /> } @else { {{ m.content }} }
                @if (m.citations?.length) {
                  <div class="cites">
                    @for (c of m.citations; track c.number) {
                      @if (c.cited) { <span class="tag" [matTooltip]="c.snippet">[{{ c.number }}] {{ c.title }}</span> }
                    }
                  </div>
                }
                @if (m.provider) {
                  <div class="meta muted">{{ m.provider }}/{{ m.model }} · {{ m.inputTokens }}→{{ m.outputTokens }} tokens · {{ m.latencyMs | number }} ms</div>
                }
              </div>
            </div>
          } @empty {
            <ca-empty text="Ask anything. With grounding on, try: “How do we roll back a bad release?”" icon="forum" />
          }
        </div>
        <ca-error [message]="error()" />
        <form class="composer" (ngSubmit)="send()">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" class="full">
            <textarea matInput name="draft" [(ngModel)]="draft" rows="2" placeholder="Message CodeAtlas…" (keydown.enter)="enter($event)" [disabled]="sending()"></textarea>
          </mat-form-field>
          @if (sending()) {
            <button mat-stroked-button type="button" (click)="stop()"><mat-icon>stop</mat-icon> Stop</button>
          } @else {
            <button mat-flat-button type="submit" [disabled]="!draft.trim()"><mat-icon>send</mat-icon> Send</button>
          }
        </form>
      </section>
    </div>
  `,
  styles: `
    .layout { display: grid; grid-template-columns: 280px 1fr; gap: 16px; height: calc(100vh - 190px); min-height: 520px; }
    .side { display: flex; flex-direction: column; gap: 12px; overflow: hidden; }
    .list { overflow: auto; display: flex; flex-direction: column; gap: 4px; }
    .conv { position: relative; padding: 8px 40px 8px 10px; border-radius: 8px; cursor: pointer; }
    .conv:hover, .conv.active { background: var(--surface-2); }
    .conv .title { font-weight: 550; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .conv .del { position: absolute; right: 0; top: 2px; transform: scale(.8); }
    .small { font-size: 12px; }
    .chat { display: flex; flex-direction: column; min-height: 0; }
    .provider { width: 260px; }
    .messages { flex: 1; overflow: auto; padding: 12px 4px; display: flex; flex-direction: column; gap: 12px; }
    .msg { display: flex; } .msg.user { justify-content: flex-end; }
    .bubble { max-width: 78%; padding: 10px 14px; border-radius: 14px; background: var(--surface-2); line-height: 1.5; }
    .msg.user .bubble { background: color-mix(in srgb, var(--series-1) 16%, transparent); white-space: pre-wrap; }
    .meta { font-size: 11.5px; margin-top: 6px; }
    .cites { margin-top: 8px; }
    .composer { display: flex; gap: 10px; align-items: center; }
    @media (max-width: 900px) { .layout { grid-template-columns: 1fr; height: auto; } .side { max-height: 220px; } }
  `,
})
export class WorkspacePage implements OnInit {
  private readonly api = inject(ApiService);
  readonly conversations = signal<any[]>([]);
  readonly active = signal<any>(null);
  readonly messages = signal<Msg[]>([]);
  readonly providers = signal<string[]>([]);
  readonly sending = signal(false);
  readonly error = signal<string | null>(null);
  readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');
  draft = '';
  useRag = true;
  provider = '';
  private abort?: AbortController;

  async ngOnInit(): Promise<void> {
    try {
      const [convs, provs] = await Promise.all([this.api.get<any[]>('/api/chat/conversations'), this.api.get<any[]>('/api/gateway/providers')]);
      this.conversations.set(convs);
      this.providers.set(provs.filter((p) => p.configured && p.enabled).map((p) => p.provider));
      if (convs.length) await this.open(convs[0]);
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async newConversation(): Promise<any> {
    const c = await this.api.post<any>('/api/chat/conversations', { useRag: this.useRag });
    this.conversations.update((l) => [c, ...l]);
    this.active.set(c);
    this.messages.set([]);
    return c;
  }

  async open(c: any): Promise<void> {
    this.active.set(c);
    this.useRag = c.useRag;
    const msgs = await this.api.get<any[]>(`/api/chat/conversations/${c.id}/messages`);
    this.messages.set(msgs.map((m) => ({ ...m, citations: Array.isArray(m.citations) ? m.citations : [] })));
    this.scroll();
  }

  async remove(c: any, ev: Event): Promise<void> {
    ev.stopPropagation();
    await this.api.delete(`/api/chat/conversations/${c.id}`);
    this.conversations.update((l) => l.filter((x) => x.id !== c.id));
    if (this.active()?.id === c.id) {
      this.active.set(null);
      this.messages.set([]);
    }
  }

  enter(ev: Event): void {
    const k = ev as KeyboardEvent;
    if (!k.shiftKey) {
      k.preventDefault();
      this.send();
    }
  }

  stop(): void {
    this.abort?.abort();
  }

  async send(): Promise<void> {
    const text = this.draft.trim();
    if (!text || this.sending()) return;
    this.error.set(null);
    const conv = this.active() ?? (await this.newConversation());
    this.draft = '';
    const reply: Msg = { role: 'assistant', content: '', streaming: true };
    this.messages.update((m) => [...m, { role: 'user', content: text }, reply]);
    this.sending.set(true);
    this.abort = new AbortController();
    const update = (patch: Partial<Msg>) => {
      Object.assign(reply, patch);
      this.messages.update((m) => [...m]);
      this.scroll();
    };
    try {
      await this.api.stream(`/api/chat/conversations/${conv.id}/messages`, { content: text, useRag: this.useRag, provider: this.provider || null },
        (event, data) => {
          if (event === 'delta') update({ content: reply.content + data.text });
          else if (event === 'done') update({ content: data.answer, citations: data.citations ?? [], streaming: false, ...(data.usage ?? {}) });
          else if (event === 'error') throw new Error(data.message);
        }, this.abort.signal);
      this.conversations.set(await this.api.get<any[]>('/api/chat/conversations'));
    } catch (e) {
      if ((e as Error).name !== 'AbortError') this.error.set((e as Error).message);
      update({ streaming: false });
    } finally {
      this.sending.set(false);
    }
  }

  private scroll(): void {
    queueMicrotask(() => {
      const el = this.scroller()?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}
