import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AuthService } from './auth.service';
import { config } from './config';

/** Thin promise-based API wrapper. Errors are normalised to Error(message from problem details). */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  url(path: string): string {
    return `${config().apiUrl}${path}`;
  }

  get<T>(path: string): Promise<T> {
    return this.wrap(firstValueFrom(this.http.get<T>(this.url(path))));
  }

  post<T>(path: string, body: unknown = {}, headers?: Record<string, string>): Promise<T> {
    return this.wrap(firstValueFrom(this.http.post<T>(this.url(path), body, { headers: new HttpHeaders(headers ?? {}) })));
  }

  put<T>(path: string, body: unknown = {}): Promise<T> {
    return this.wrap(firstValueFrom(this.http.put<T>(this.url(path), body)));
  }

  patch<T>(path: string, body: unknown = {}): Promise<T> {
    return this.wrap(firstValueFrom(this.http.patch<T>(this.url(path), body)));
  }

  delete<T>(path: string): Promise<T> {
    return this.wrap(firstValueFrom(this.http.delete<T>(this.url(path))));
  }

  upload<T>(path: string, file: File, extra: Record<string, string> = {}): Promise<T> {
    const form = new FormData();
    form.append('file', file);
    const qs = new URLSearchParams(extra).toString();
    return this.wrap(firstValueFrom(this.http.post<T>(this.url(path) + (qs ? `?${qs}` : ''), form)));
  }

  /**
   * POST that returns text/event-stream (EventSource cannot POST or send headers), parsed incrementally.
   */
  async stream(path: string, body: unknown, onEvent: (event: string, data: any) => void, signal?: AbortSignal): Promise<void> {
    const send = () =>
      fetch(this.url(path), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream', Authorization: `Bearer ${this.auth.token()}` },
        body: JSON.stringify(body),
        signal,
      });
    let res = await send();
    if (res.status === 401 && (await this.auth.refresh())) res = await send();
    if (!res.ok || !res.body) {
      const err = await res.json().catch(() => ({}));
      throw new Error(err?.detail ?? `Request failed (${res.status})`);
    }
    await parseSse(res.body, onEvent);
  }

  private async wrap<T>(p: Promise<T>): Promise<T> {
    try {
      return await p;
    } catch (e) {
      throw new Error(errorMessage(e));
    }
  }
}

export function errorMessage(e: unknown): string {
  if (e instanceof HttpErrorResponse) {
    if (e.status === 0) return 'Cannot reach the API. It may be waking up (free hosting sleeps when idle) - retry in a few seconds.';
    return e.error?.detail ?? e.error?.title ?? `Request failed (${e.status})`;
  }
  return e instanceof Error ? e.message : String(e);
}

/** Minimal SSE parser over a ReadableStream (handles events split across chunks). */
export async function parseSse(body: ReadableStream<Uint8Array>, onEvent: (event: string, data: any) => void): Promise<void> {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let idx: number;
    while ((idx = buffer.search(/\r?\n\r?\n/)) >= 0) {
      const raw = buffer.slice(0, idx);
      buffer = buffer.slice(idx).replace(/^\r?\n\r?\n/, '');
      let event = 'message';
      const data: string[] = [];
      for (const line of raw.split(/\r?\n/)) {
        if (line.startsWith('event:')) event = line.slice(6).trim();
        else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
      }
      if (data.length) {
        const text = data.join('\n');
        let parsed: any = text;
        try {
          parsed = JSON.parse(text);
        } catch {
          /* plain text */
        }
        onEvent(event, parsed);
      }
    }
  }
}
