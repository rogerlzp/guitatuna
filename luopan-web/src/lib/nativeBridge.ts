import { downloadJson } from './format.ts';

export interface NativeCompassSample {
  readonly heading: number;
  readonly pitch: number;
  readonly roll: number;
  readonly fieldUt: number;
  readonly accuracy: number; // 0=不可靠, 1=低, 2=中, 3=高
  readonly source: string;
}

interface LuopanNativeInterface {
  startCompass?: () => boolean;
  stopCompass?: () => void;
  hasCompassSensor?: () => boolean;
  requestLocation?: () => void;
  exportJson?: (filename: string, content: string) => boolean;
  copyText?: (text: string) => boolean;
  setSystemBarTheme?: (isDark: boolean) => void;
}

declare global {
  interface Window {
    LuopanNative?: LuopanNativeInterface;
    __onNativeCompass?: (sample: NativeCompassSample) => void;
    __onNativeLocation?: (res: { ok: boolean; lat?: number; lon?: number; reason?: string }) => void;
  }
}

export function isNativeAndroid(): boolean {
  return typeof window !== 'undefined' && typeof window.LuopanNative === 'object' && window.LuopanNative !== null;
}

export function hasNativeCompassSensor(): boolean {
  try {
    return Boolean(window.LuopanNative?.hasCompassSensor?.());
  } catch {
    return false;
  }
}

export function startNativeCompass(cb: (sample: NativeCompassSample) => void): boolean {
  if (!isNativeAndroid() || typeof window.LuopanNative?.startCompass !== 'function') {
    return false;
  }
  window.__onNativeCompass = cb;
  try {
    return Boolean(window.LuopanNative.startCompass());
  } catch {
    return false;
  }
}

export function stopNativeCompass(): void {
  if (typeof window !== 'undefined') {
    window.__onNativeCompass = undefined;
  }
  try {
    window.LuopanNative?.stopCompass?.();
  } catch {
    // ignore
  }
}

export function requestNativeLocation(): Promise<{ ok: true; lat: number; lon: number } | { ok: false; reason: string }> {
  if (isNativeAndroid() && typeof window.LuopanNative?.requestLocation === 'function') {
    return new Promise((resolve) => {
      const timer = window.setTimeout(() => {
        window.__onNativeLocation = undefined;
        resolve({ ok: false, reason: '定位超时，请手动选择城市或输入经纬度。' });
      }, 10000);

      window.__onNativeLocation = (res) => {
        window.clearTimeout(timer);
        window.__onNativeLocation = undefined;
        if (res && res.ok && typeof res.lat === 'number' && typeof res.lon === 'number') {
          resolve({ ok: true, lat: res.lat, lon: res.lon });
        } else {
          resolve({ ok: false, reason: res?.reason || '未获取到位置权限或信号，请手动选城。' });
        }
      };

      try {
        window.LuopanNative!.requestLocation!();
      } catch {
        window.clearTimeout(timer);
        window.__onNativeLocation = undefined;
        resolve({ ok: false, reason: '原生定位不可用，请手动选城。' });
      }
    });
  }

  if (typeof navigator !== 'undefined' && 'geolocation' in navigator) {
    return new Promise((resolve) => {
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          resolve({ ok: true, lat: pos.coords.latitude, lon: pos.coords.longitude });
        },
        (err) => {
          resolve({
            ok: false,
            reason: err.code === 1 ? '定位权限未开启，可直接在下方选择城市。' : '无法获取当前位置，可直接在下方选择城市。',
          });
        },
        { enableHighAccuracy: false, timeout: 8000, maximumAge: 60000 },
      );
    });
  }

  return Promise.resolve({ ok: false, reason: '当前环境不支持自动定位，请手动选择城市。' });
}

export async function exportJsonSmart(filename: string, text: string): Promise<'native' | 'web'> {
  if (isNativeAndroid() && typeof window.LuopanNative?.exportJson === 'function') {
    try {
      const ok = window.LuopanNative.exportJson(filename, text);
      if (ok) return 'native';
    } catch {
      // fall through
    }
  }
  downloadJson(filename, text);
  return 'web';
}

export async function copyTextSmart(text: string): Promise<boolean> {
  if (isNativeAndroid() && typeof window.LuopanNative?.copyText === 'function') {
    try {
      if (window.LuopanNative.copyText(text)) return true;
    } catch {
      // fall through
    }
  }
  try {
    if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // ignore
  }
  return false;
}

export function syncSystemBarTheme(theme: 'paper' | 'ink'): void {
  const isDark = theme === 'ink';
  if (typeof document !== 'undefined') {
    document.documentElement.setAttribute('data-theme', theme);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', isDark ? '#0D1016' : '#F6F2E9');
  }
  try {
    window.LuopanNative?.setSystemBarTheme?.(isDark);
  } catch {
    // ignore
  }
}
