import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Empty, ErrorBanner, Loading, PageHeader, Stat, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-documents',
  imports: [DatePipe, DecimalPipe, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, PageHeader, StatusChip, ErrorBanner, Loading, Empty, Stat],
  template: `
    <ca-page-header title="Document intelligence"
      subtitle="PDF, DOCX, TXT, Markdown and source files are parsed, secret-redacted, screened for prompt injection, chunked by structure and embedded into pgvector." />
    <div class="grid-4">
      <ca-stat label="Documents" [value]="docs().length" />
      <ca-stat label="Chunks" [value]="stats()?.chunks ?? 0" />
      <ca-stat label="Indexed tokens" [value]="(stats()?.tokens ?? 0 | number) ?? ''" />
      <ca-stat label="Embedders in use" [value]="stats()?.embedders ?? 0" hint="Should be 1 - re-embed after switching provider" />
    </div>
    @if (auth.hasRole('DEVELOPER')) {
      <section class="panel" style="margin-top:16px">
        <h2>Upload</h2>
        <div class="row">
          <input type="file" #file accept=".pdf,.docx,.txt,.md,.markdown,.java,.ts,.js,.py,.go,.kt,.sql,.yml,.yaml" (change)="pick(file.files)" />
          <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:220px"><mat-label>Collection</mat-label><input matInput [(ngModel)]="collection" /></mat-form-field>
          <button mat-flat-button (click)="upload()" [disabled]="!selected || busy()"><mat-icon>upload</mat-icon> Upload & index</button>
          @if (auth.hasRole('ADMIN')) { <button mat-stroked-button (click)="reembed()" [disabled]="busy()"><mat-icon>autorenew</mat-icon> Re-embed all</button> }
        </div>
        <p class="muted small">Max 10 MB. Files with the same content are de-duplicated by SHA-256.</p>
      </section>
    } @else {
      <div class="banner" style="margin-top:16px">The demo account is read-only for documents. The knowledge base is preloaded with a synthetic engineering handbook (30 documents).</div>
    }
    <ca-loading [active]="busy()" />
    <ca-error [message]="error()" />
    <section class="panel scroll-x" style="margin-top:16px">
      <table class="data">
        <thead><tr><th>Title</th><th>Type</th><th>Collection</th><th class="num">Size</th><th class="num">Chunks</th><th>Status</th><th>Added</th><th></th></tr></thead>
        <tbody>
          @for (d of docs(); track d.id) {
            <tr class="clickable" (click)="toggle(d)">
              <td><strong>{{ d.title }}</strong><div class="muted small">{{ d.sourceName }}</div></td>
              <td>{{ d.contentType }}</td><td>{{ d.collection }}</td><td class="num">{{ d.sizeBytes / 1024 | number: '1.0-1' }} KB</td>
              <td class="num">{{ d.chunkCount }}</td><td><ca-status [label]="d.status" />@if (d.error) {<div class="small">{{ d.error }}</div>}</td>
              <td>{{ d.createdAt | date: 'mediumDate' }}</td>
              <td>@if (auth.hasRole('DEVELOPER')) { <button mat-icon-button (click)="remove(d, $event)" aria-label="Delete document"><mat-icon>delete</mat-icon></button> }</td>
            </tr>
            @if (expanded() === d.id) {
              <tr><td colspan="8">
                @for (c of chunks(); track c.id) {
                  <div class="chunk"><div class="muted small">#{{ c.position }} · {{ c.section || 'no section' }} · {{ c.token_count }} tokens · {{ c.embedder }}</div>{{ c.preview }}</div>
                }
              </td></tr>
            }
          } @empty {
            <tr><td colspan="8"><ca-empty text="No documents yet" icon="description" /></td></tr>
          }
        </tbody>
      </table>
    </section>
  `,
  styles: `.small { font-size: 12px; } .chunk { padding: 8px 10px; border-left: 3px solid var(--series-1); background: var(--surface-2); margin: 6px 0; border-radius: 0 8px 8px 0; font-size: 13px; }`,
})
export class DocumentsPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly docs = signal<any[]>([]);
  readonly stats = signal<any>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly expanded = signal<string | null>(null);
  readonly chunks = signal<any[]>([]);
  selected: File | null = null;
  collection = 'default';

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    this.busy.set(true);
    try {
      const [d, s] = await Promise.all([this.api.get<any[]>('/api/documents'), this.api.get<any>('/api/documents/stats')]);
      this.docs.set(d);
      this.stats.set(s);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }

  pick(files: FileList | null): void {
    this.selected = files?.[0] ?? null;
  }

  async upload(): Promise<void> {
    if (!this.selected) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      const d = await this.api.upload<any>('/api/documents', this.selected, { collection: this.collection });
      if (d.status === 'FAILED') this.error.set(`Indexing failed: ${d.error}`);
      await this.load();
    } catch (e) {
      this.error.set((e as Error).message);
      this.busy.set(false);
    }
  }

  async reembed(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.post('/api/documents/reembed');
      await this.load();
    } catch (e) {
      this.error.set((e as Error).message);
      this.busy.set(false);
    }
  }

  async toggle(d: any): Promise<void> {
    if (this.expanded() === d.id) {
      this.expanded.set(null);
      return;
    }
    this.chunks.set(await this.api.get<any[]>(`/api/documents/${d.id}/chunks`));
    this.expanded.set(d.id);
  }

  async remove(d: any, ev: Event): Promise<void> {
    ev.stopPropagation();
    if (!confirm(`Delete "${d.title}" and its chunks?`)) return;
    await this.api.delete(`/api/documents/${d.id}`);
    await this.load();
  }
}
