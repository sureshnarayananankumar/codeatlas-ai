import { Injectable, computed, signal } from '@angular/core';
import { config } from './config';
import { storage } from './storage';

export interface SessionUser {
  id: string;
  email: string;
  displayName: string;
  role: 'DEMO' | 'VIEWER' | 'DEVELOPER' | 'MAINTAINER' | 'ADMIN';
  tenantId: string;
  organization: string;
  demo: boolean;
}

interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
  user: SessionUser;
}

const ORDER = ['VIEWER', 'DEVELOPER', 'MAINTAINER', 'ADMIN'];

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly access = signal<string | null>(storage.get('ca.access'));
  private refreshToken = storage.get('ca.refresh');
  readonly user = signal<SessionUser | null>(JSON.parse(storage.get('ca.user') ?? 'null'));
  readonly isAuthenticated = computed(() => !!this.access() && !!this.user());
  private refreshing: Promise<boolean> | null = null;

  token(): string | null {
    return this.access();
  }

  /** DEMO is a separate restricted role, never "at least" anything. */
  hasRole(min: string): boolean {
    const r = this.user()?.role;
    if (!r || r === 'DEMO') return false;
    return ORDER.indexOf(r) >= ORDER.indexOf(min);
  }

  async login(email: string, password: string): Promise<void> {
    await this.signIn('/api/auth/login', { email, password });
  }

  /** One-click public demo session (restricted DEMO role, synthetic data). */
  async loginDemo(): Promise<void> {
    await this.signIn('/api/auth/demo', {});
  }

  private async signIn(path: string, payload: object): Promise<void> {
    const res = await fetch(`${config().apiUrl}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    const body = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(body?.detail ?? `Login failed (${res.status})`);
    this.store(body as TokenResponse);
  }

  /** Single-flight refresh; returns false if the session cannot be renewed. */
  refresh(): Promise<boolean> {
    if (!this.refreshToken) return Promise.resolve(false);
    this.refreshing ??= fetch(`${config().apiUrl}/api/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: this.refreshToken }),
    })
      .then(async (r) => {
        if (!r.ok) return false;
        this.store((await r.json()) as TokenResponse);
        return true;
      })
      .catch(() => false)
      .finally(() => (this.refreshing = null));
    return this.refreshing;
  }

  logout(): void {
    this.access.set(null);
    this.user.set(null);
    this.refreshToken = null;
    ['ca.access', 'ca.refresh', 'ca.user'].forEach((k) => storage.remove(k));
  }

  private store(t: TokenResponse): void {
    this.access.set(t.accessToken);
    this.refreshToken = t.refreshToken;
    this.user.set(t.user);
    storage.set('ca.access', t.accessToken);
    storage.set('ca.refresh', t.refreshToken);
    storage.set('ca.user', JSON.stringify(t.user));
  }
}
