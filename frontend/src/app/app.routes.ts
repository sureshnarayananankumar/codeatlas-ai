import { Routes } from '@angular/router';
import { authGuard, roleGuard } from './core/guards';
import { Shell } from './layout/shell';

export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./pages/login').then((m) => m.LoginPage) },
  {
    path: '',
    component: Shell,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      { path: 'dashboard', loadComponent: () => import('./pages/dashboard').then((m) => m.DashboardPage), title: 'Dashboard' },
      { path: 'workspace', loadComponent: () => import('./pages/workspace').then((m) => m.WorkspacePage), title: 'AI workspace' },
      { path: 'providers', loadComponent: () => import('./pages/providers').then((m) => m.ProvidersPage), title: 'Model gateway' },
      { path: 'documents', loadComponent: () => import('./pages/documents').then((m) => m.DocumentsPage), title: 'Documents' },
      { path: 'search', loadComponent: () => import('./pages/search').then((m) => m.SearchPage), title: 'RAG search' },
      { path: 'code', loadComponent: () => import('./pages/code').then((m) => m.CodePage), title: 'Code intelligence' },
      { path: 'github', loadComponent: () => import('./pages/github').then((m) => m.GithubPage), title: 'GitHub' },
      { path: 'agents', loadComponent: () => import('./pages/agents').then((m) => m.AgentsPage), title: 'Agent centre' },
      { path: 'agents/runs/:id', loadComponent: () => import('./pages/run-detail').then((m) => m.RunDetailPage), title: 'Workflow run' },
      { path: 'evaluation', loadComponent: () => import('./pages/evaluation').then((m) => m.EvaluationPage), title: 'RAG evaluation' },
      { path: 'mcp', loadComponent: () => import('./pages/mcp').then((m) => m.McpPage), title: 'MCP registry' },
      { path: 'cli', loadComponent: () => import('./pages/docs').then((m) => m.CliDocsPage), title: 'Developer CLI' },
      { path: 'api-docs', loadComponent: () => import('./pages/docs').then((m) => m.ApiDocsPage), title: 'API' },
      { path: 'analytics', loadComponent: () => import('./pages/analytics').then((m) => m.AnalyticsPage), title: 'AI usage & cost' },
      { path: 'monitoring', loadComponent: () => import('./pages/monitoring').then((m) => m.MonitoringPage), title: 'Agent monitoring' },
      { path: 'governance', loadComponent: () => import('./pages/governance').then((m) => m.GovernancePage), title: 'Security & governance' },
      { path: 'settings', loadComponent: () => import('./pages/settings').then((m) => m.SettingsPage), title: 'Settings' },
      { path: 'admin', canActivate: [roleGuard('ADMIN')], loadComponent: () => import('./pages/admin').then((m) => m.AdminPage), title: 'Administration' },
    ],
  },
  { path: '**', redirectTo: '' },
];
