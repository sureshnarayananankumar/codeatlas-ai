/** Runtime configuration loaded from /config.json so one build can target any backend. */
export interface RuntimeConfig {
  apiUrl: string;
}

let current: RuntimeConfig = { apiUrl: 'http://localhost:8080' };

export async function loadConfig(): Promise<void> {
  try {
    const res = await fetch('config.json', { cache: 'no-store' });
    if (res.ok) {
      const c = (await res.json()) as Partial<RuntimeConfig>;
      if (c.apiUrl) current = { apiUrl: c.apiUrl.replace(/\/$/, '') };
    }
  } catch {
    // keep defaults
  }
}

export function config(): RuntimeConfig {
  return current;
}
