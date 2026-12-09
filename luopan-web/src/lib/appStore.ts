export type ThemeMode = 'paper' | 'ink';

export interface LocationState {
  readonly cityName: string;
  readonly lat: number;
  readonly lon: number;
  readonly zone: number;
}

export interface BirthProfile {
  readonly id: string;
  readonly label: string;
  readonly utcMs: number;
  readonly longitude: number;
  readonly cityName?: string;
}

const THEME_KEY = 'luopan-web.theme.v1';
const LOCATION_KEY = 'luopan-web.location.v1';
const PROFILES_KEY = 'luopan-web.birth-profiles.v1';
const LEGACY_BIRTH_KEY = 'luopan-web.birth.v1';
const FAVORITE_HEX_KEY = 'luopan-web.yijing-favs.v1';

export const DEFAULT_LOCATION: LocationState = {
  cityName: '上海',
  lat: 31.2304,
  lon: 121.4737,
  zone: 8,
};

export function loadTheme(): ThemeMode {
  try {
    const raw = window.localStorage.getItem(THEME_KEY);
    return raw === 'ink' ? 'ink' : 'paper';
  } catch {
    return 'paper';
  }
}

export function saveTheme(mode: ThemeMode): void {
  try {
    window.localStorage.setItem(THEME_KEY, mode);
  } catch {
    // ignore
  }
}

export function loadLocation(): LocationState {
  try {
    const raw = window.localStorage.getItem(LOCATION_KEY);
    if (!raw) return DEFAULT_LOCATION;
    const p = JSON.parse(raw) as Partial<LocationState>;
    if (typeof p.lat === 'number' && Number.isFinite(p.lat) && typeof p.lon === 'number' && Number.isFinite(p.lon)) {
      return {
        cityName: typeof p.cityName === 'string' && p.cityName.trim() ? p.cityName : '自定义位置',
        lat: p.lat,
        lon: p.lon,
        zone: typeof p.zone === 'number' && Number.isFinite(p.zone) ? p.zone : 8,
      };
    }
    return DEFAULT_LOCATION;
  } catch {
    return DEFAULT_LOCATION;
  }
}

export function saveLocation(loc: LocationState): void {
  try {
    window.localStorage.setItem(LOCATION_KEY, JSON.stringify(loc));
  } catch {
    // ignore
  }
}

export function loadBirthProfiles(): BirthProfile[] {
  try {
    const raw = window.localStorage.getItem(PROFILES_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as unknown;
      if (Array.isArray(parsed)) {
        return parsed.filter(
          (x): x is BirthProfile =>
            typeof x === 'object' &&
            x !== null &&
            typeof (x as BirthProfile).id === 'string' &&
            typeof (x as BirthProfile).utcMs === 'number' &&
            typeof (x as BirthProfile).longitude === 'number',
        );
      }
    }
    // 兼容旧版单条生辰
    const legacy = window.localStorage.getItem(LEGACY_BIRTH_KEY);
    if (legacy) {
      const v = JSON.parse(legacy) as { utcMs?: number; longitude?: number; label?: string };
      if (typeof v.utcMs === 'number' && typeof v.longitude === 'number') {
        const migrated: BirthProfile = {
          id: 'migrated-1',
          label: typeof v.label === 'string' && v.label.trim() ? v.label : '默认生辰',
          utcMs: v.utcMs,
          longitude: v.longitude,
        };
        saveBirthProfiles([migrated]);
        return [migrated];
      }
    }
    return [];
  } catch {
    return [];
  }
}

export function saveBirthProfiles(list: readonly BirthProfile[]): void {
  try {
    window.localStorage.setItem(PROFILES_KEY, JSON.stringify(list));
  } catch {
    // ignore
  }
}

export function loadFavoriteHexagrams(): number[] {
  try {
    const raw = window.localStorage.getItem(FAVORITE_HEX_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as unknown;
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((x): x is number => typeof x === 'number' && x >= 0 && x <= 63);
  } catch {
    return [];
  }
}

export function saveFavoriteHexagrams(bitsList: readonly number[]): void {
  try {
    window.localStorage.setItem(FAVORITE_HEX_KEY, JSON.stringify(bitsList));
  } catch {
    // ignore
  }
}

export function clearAllLocalData(): void {
  try {
    window.localStorage.removeItem(PROFILES_KEY);
    window.localStorage.removeItem(LEGACY_BIRTH_KEY);
    window.localStorage.removeItem(LOCATION_KEY);
    window.localStorage.removeItem(FAVORITE_HEX_KEY);
  } catch {
    // ignore
  }
}
