import { TestBed } from '@angular/core/testing';
import { AuthService } from './auth.service';
import { parseSse } from './api.service';

function streamOf(chunks: string[]): ReadableStream<Uint8Array> {
  const enc = new TextEncoder();
  return new ReadableStream({
    start(c) {
      chunks.forEach((x) => c.enqueue(enc.encode(x)));
      c.close();
    },
  });
}

describe('parseSse', () => {
  it('parses events split across chunks', async () => {
    const events: [string, any][] = [];
    await parseSse(streamOf(['event: delta\ndata: {"te', 'xt":"Hel"}\n\n', 'event: delta\ndata: {"text":"lo"}\n\nevent: done\ndata: {"ok":true}\n\n']), (e, d) =>
      events.push([e, d]),
    );
    expect(events).toEqual([['delta', { text: 'Hel' }], ['delta', { text: 'lo' }], ['done', { ok: true }]]);
  });

  it('handles CRLF and plain-text data', async () => {
    const events: [string, any][] = [];
    await parseSse(streamOf(['data: hello\r\n\r\n']), (e, d) => events.push([e, d]));
    expect(events).toEqual([['message', 'hello']]);
  });
});

describe('AuthService.hasRole', () => {
  it('orders roles and never lets DEMO satisfy a role check', () => {
    const auth = TestBed.inject(AuthService);
    auth.user.set({ id: '1', email: 'a', displayName: 'a', role: 'MAINTAINER', tenantId: 't', organization: 'o', demo: false });
    expect(auth.hasRole('DEVELOPER')).toBe(true);
    expect(auth.hasRole('ADMIN')).toBe(false);
    auth.user.set({ id: '1', email: 'a', displayName: 'a', role: 'DEMO', tenantId: 't', organization: 'o', demo: true });
    expect(auth.hasRole('VIEWER')).toBe(false);
  });
});
