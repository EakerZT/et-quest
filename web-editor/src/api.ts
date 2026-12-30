import type { AllQuestOption, Chapter, PackSummary, RegistryEntry, ValidationResponse } from './types';

function appendComponentsQuery(url: string, components?: Record<string, unknown>): string {
  if (!components || Object.keys(components).length === 0) return url;
  return `${url}?components=${encodeURIComponent(JSON.stringify(components))}`;
}

export function itemIconUrl(itemId?: string, components?: Record<string, unknown>): string | null {
  if (!itemId) return null;
  const parts = itemId.includes(':') ? itemId.split(':', 2) : ['minecraft', itemId];
  if (!parts[0] || !parts[1]) return null;
  const base = `/api/assets/icon/item/${encodeURIComponent(parts[0])}/${parts[1]
    .split('/')
    .map(encodeURIComponent)
    .join('/')}`;
  return appendComponentsQuery(base, components);
}

export function fluidIconUrl(fluidId?: string, components?: Record<string, unknown>): string | null {
  if (!fluidId) return null;
  const parts = fluidId.includes(':') ? fluidId.split(':', 2) : ['minecraft', fluidId];
  if (!parts[0] || !parts[1]) return null;
  const base = `/api/assets/icon/fluid/${encodeURIComponent(parts[0])}/${parts[1]
    .split('/')
    .map(encodeURIComponent)
    .join('/')}`;
  return appendComponentsQuery(base, components);
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(init.headers as Record<string, string> | undefined),
  };
  const res = await fetch(path, { ...init, headers });
  const text = await res.text();
  const data = text ? JSON.parse(text) : {};
  if (!res.ok) {
    const msg = data?.message || data?.error || `HTTP ${res.status}`;
    const err = new Error(msg) as Error & { status?: number; payload?: unknown };
    err.status = res.status;
    err.payload = data;
    throw err;
  }
  return data as T;
}

export interface LangBundle {
  locales: string[];
  entries: Record<string, Record<string, string>>;
}

export interface PlayerInventoryResponse {
  player: string;
  items: Array<RegistryEntry & { count: number; slot: number; components?: Record<string, unknown> }>;
  fluids: Array<RegistryEntry & { amount: number }>;
}

export const api = {
  getPack: () => request<PackSummary>('/api/pack'),
  getAllQuests: () => request<{ quests: AllQuestOption[] }>('/api/quests'),
  getPlayerInventory: () => request<PlayerInventoryResponse>('/api/player/inventory'),
  putPack: (payload: {
    config?: Record<string, unknown>;
    chapter_groups?: Array<{ id: string; title: string; order_index: number }>;
  }) =>
    request<ValidationResponse>('/api/pack', {
      method: 'PUT',
      body: JSON.stringify(payload),
    }),
  getChapter: (id: string) => request<Chapter>(`/api/chapters/${encodeURIComponent(id)}`),
  putChapter: (chapter: Chapter) =>
    request<ValidationResponse>(`/api/chapters/${encodeURIComponent(chapter.id)}`, {
      method: 'PUT',
      body: JSON.stringify(chapter),
    }),
  deleteChapter: (id: string) =>
    request<ValidationResponse>(`/api/chapters/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  autoLayout: (id: string, spacingX = 2.5, spacingY = 1.8) =>
    request<Chapter>(`/api/chapters/${encodeURIComponent(id)}/auto-layout`, {
      method: 'POST',
      body: JSON.stringify({ spacing_x: spacingX, spacing_y: spacingY }),
    }),
  validate: () => request<ValidationResponse>('/api/validate', { method: 'POST' }),
  reload: () => request<ValidationResponse>('/api/reload', { method: 'POST' }),
  getLang: () => request<LangBundle>('/api/lang'),
  putLang: (locale: string, entries: Record<string, string>) =>
    request<{ ok: boolean; locale: string }>(`/api/lang/${encodeURIComponent(locale)}`, {
      method: 'PUT',
      body: JSON.stringify(entries),
    }),
  searchItems: (q: string, mod = '', limit = 30) =>
    request<{ total: number; items: RegistryEntry[] }>(
      `/api/registry/items?q=${encodeURIComponent(q)}&mod=${encodeURIComponent(mod)}&limit=${limit}`
    ),
  searchFluids: (q: string, limit = 30) =>
    request<{ total: number; fluids: RegistryEntry[] }>(
      `/api/registry/fluids?q=${encodeURIComponent(q)}&limit=${limit}`
    ),
  searchTags: (type: 'item' | 'fluid', q: string, limit = 30) =>
    request<{ type: string; tags: string[] }>(
      `/api/registry/tags?type=${type}&q=${encodeURIComponent(q)}&limit=${limit}`
    ),
};
