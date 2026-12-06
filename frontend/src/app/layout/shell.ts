import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { BreakpointObserver } from '@angular/cdk/layout';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { AuthService } from '../core/auth.service';
import { ThemeService } from '../core/theme.service';

interface NavItem {
  path: string;
  label: string;
  icon: string;
  role?: string;
}

@Component({
  selector: 'ca-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatSidenavModule, MatToolbarModule, MatIconModule, MatButtonModule, MatMenuModule, MatTooltipModule],
  template: `
    <mat-sidenav-container class="container">
      <mat-sidenav [mode]="mobile() ? 'over' : 'side'" [opened]="!mobile() || navOpen()" (closedStart)="navOpen.set(false)" class="nav">
        <div class="brand">
          <span class="logo" aria-hidden="true"><mat-icon>hub</mat-icon></span>
          <div><div class="name">CodeAtlas AI</div><div class="muted small">AI engineering platform</div></div>
        </div>
        @for (group of groups; track group.title) {
          <div class="group">{{ group.title }}</div>
          @for (item of group.items; track item.path) {
            @if (!item.role || auth.hasRole(item.role)) {
              <a class="item" [routerLink]="item.path" routerLinkActive="active" (click)="mobile() && navOpen.set(false)">
                <mat-icon>{{ item.icon }}</mat-icon><span>{{ item.label }}</span>
              </a>
            }
          }
        }
      </mat-sidenav>
      <mat-sidenav-content>
        <mat-toolbar class="toolbar">
          @if (mobile()) {
            <button mat-icon-button (click)="navOpen.set(true)" aria-label="Open navigation"><mat-icon>menu</mat-icon></button>
          }
          <span class="org">{{ user()?.organization }}</span>
          @if (user()?.demo) { <span class="demo-pill" matTooltip="Synthetic data, restricted permissions, simulated GitHub writes">Public demo</span> }
          <span class="spacer"></span>
          <button mat-icon-button (click)="theme.toggle()" [attr.aria-label]="'Switch to ' + (theme.mode() === 'dark' ? 'light' : 'dark') + ' theme'"
                  [matTooltip]="theme.mode() === 'dark' ? 'Light theme' : 'Dark theme'">
            <mat-icon>{{ theme.mode() === 'dark' ? 'light_mode' : 'dark_mode' }}</mat-icon>
          </button>
          <button mat-button [matMenuTriggerFor]="menu" class="user-btn">
            <mat-icon>account_circle</mat-icon> {{ user()?.displayName }} <span class="muted small">· {{ user()?.role }}</span>
          </button>
          <mat-menu #menu="matMenu">
            <a mat-menu-item routerLink="/settings"><mat-icon>key</mat-icon>API tokens</a>
            <button mat-menu-item (click)="logout()"><mat-icon>logout</mat-icon>Sign out</button>
          </mat-menu>
        </mat-toolbar>
        <main class="content"><router-outlet /></main>
      </mat-sidenav-content>
    </mat-sidenav-container>
  `,
  styles: `
    .container { height: 100vh; background: var(--surface-0); }
    .nav { width: 248px; background: var(--surface-1); border-right: 1px solid var(--border); padding: 12px 10px 24px; }
    .brand { display: flex; gap: 10px; align-items: center; padding: 6px 8px 14px; }
    .logo { width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; color: #fff;
      background: linear-gradient(135deg, var(--series-1), var(--series-7)); }
    .name { font-weight: 700; letter-spacing: -.01em; }
    .small { font-size: 12px; }
    .group { font-size: 11px; text-transform: uppercase; letter-spacing: .08em; color: var(--text-secondary); padding: 14px 10px 4px; }
    .item { display: flex; align-items: center; gap: 12px; padding: 7px 10px; border-radius: 8px; color: var(--text-primary); text-decoration: none; font-size: 13.5px; }
    .item mat-icon { font-size: 20px; width: 20px; height: 20px; color: var(--text-secondary); }
    .item:hover { background: var(--surface-2); }
    .item.active { background: color-mix(in srgb, var(--series-1) 14%, transparent); color: var(--series-1); font-weight: 600; }
    .item.active mat-icon { color: var(--series-1); }
    .toolbar { position: sticky; top: 0; z-index: 2; background: color-mix(in srgb, var(--surface-1) 92%, transparent); backdrop-filter: blur(8px);
      border-bottom: 1px solid var(--border); height: 56px; font-size: 14px; gap: 8px; }
    .org { font-weight: 600; }
    .demo-pill { font-size: 12px; padding: 2px 10px; border-radius: 999px; background: color-mix(in srgb, var(--series-4) 20%, transparent); border: 1px solid var(--series-4); }
    .spacer { flex: 1; }
    .content { padding: 24px clamp(14px, 3vw, 32px) 48px; max-width: 1480px; margin: 0 auto; }
    .user-btn mat-icon { margin-right: 4px; }
  `,
})
export class Shell {
  readonly auth = inject(AuthService);
  readonly theme = inject(ThemeService);
  private readonly router = inject(Router);
  readonly user = this.auth.user;
  readonly navOpen = signal(false);
  readonly mobile = toSignal(inject(BreakpointObserver).observe('(max-width: 960px)').pipe(map((r) => r.matches)), { initialValue: false });

  readonly groups: { title: string; items: NavItem[] }[] = [
    { title: 'Overview', items: [{ path: '/dashboard', label: 'Executive dashboard', icon: 'space_dashboard' }, { path: '/workspace', label: 'AI workspace', icon: 'forum' }] },
    {
      title: 'Knowledge',
      items: [
        { path: '/documents', label: 'Documents', icon: 'description' },
        { path: '/search', label: 'RAG search', icon: 'manage_search' },
        { path: '/evaluation', label: 'RAG evaluation', icon: 'analytics' },
      ],
    },
    {
      title: 'Engineering',
      items: [
        { path: '/code', label: 'Code intelligence', icon: 'code' },
        { path: '/github', label: 'GitHub', icon: 'merge' },
        { path: '/agents', label: 'Agent centre', icon: 'smart_toy' },
        { path: '/monitoring', label: 'Agent monitoring', icon: 'monitor_heart' },
      ],
    },
    {
      title: 'Platform',
      items: [
        { path: '/providers', label: 'Model gateway', icon: 'device_hub' },
        { path: '/analytics', label: 'Usage & cost', icon: 'payments' },
        { path: '/mcp', label: 'MCP registry', icon: 'extension' },
        { path: '/cli', label: 'Developer CLI', icon: 'terminal' },
        { path: '/api-docs', label: 'API', icon: 'api' },
      ],
    },
    {
      title: 'Governance',
      items: [
        { path: '/governance', label: 'Security & audit', icon: 'shield' },
        { path: '/admin', label: 'Administration', icon: 'admin_panel_settings', role: 'ADMIN' },
      ],
    },
  ];

  logout(): void {
    this.auth.logout();
    this.router.navigate(['/login']);
  }
}
