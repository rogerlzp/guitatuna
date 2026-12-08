/**
 * 生辰本地存储。
 *
 * 硬规则：生辰只留在本机浏览器（localStorage），可导出、可删除；
 * 本项目不做任何埋点，因此不存在「生辰被带走」的路径。
 */
const KEY = 'luopan-web.birth.v1';

export interface BirthRecord {
  readonly utcMs: number;
  readonly longitude: number;
  readonly label: string;
}

export function loadBirth(): BirthRecord | null {
  try {
    const raw = window.localStorage.getItem(KEY);
    if (raw === null) return null;
    const v = JSON.parse(raw) as Partial<BirthRecord>;
    if (typeof v.utcMs !== 'number' || typeof v.longitude !== 'number') return null;
    return { utcMs: v.utcMs, longitude: v.longitude, label: typeof v.label === 'string' ? v.label : '' };
  } catch {
    return null;
  }
}

export function saveBirth(r: BirthRecord): void {
  window.localStorage.setItem(KEY, JSON.stringify(r));
}

export function clearBirth(): void {
  window.localStorage.removeItem(KEY);
}
