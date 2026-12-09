/** 北京时间偏移（毫秒） */
export const BJ_OFFSET_MS = 8 * 3600 * 1000;

export function pad(n: number): string {
  return n < 10 ? '0' + n : String(n);
}

/** 把 UTC 毫秒格式化成北京时间字符串；空值显示为 — */
export function fmtBj(utcMs: number | null | undefined, withSeconds = false): string {
  if (utcMs === null || utcMs === undefined || !Number.isFinite(utcMs)) return '—';
  const d = new Date(utcMs + BJ_OFFSET_MS);
  const s =
    d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1) + '-' + pad(d.getUTCDate()) +
    ' ' + pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes());
  return withSeconds ? s + ':' + pad(d.getUTCSeconds()) : s;
}

/** 仅输出北京时间时分（HH:MM） */
export function fmtTimeOnly(utcMs: number | null | undefined): string {
  if (utcMs === null || utcMs === undefined || !Number.isFinite(utcMs)) return '—';
  const d = new Date(utcMs + BJ_OFFSET_MS);
  return pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes());
}

/** datetime-local 的值（按北京时间解释） */
export function toBjInput(utcMs: number): string {
  const d = new Date(utcMs + BJ_OFFSET_MS);
  return (
    d.getUTCFullYear() + '-' + pad(d.getUTCMonth() + 1) + '-' + pad(d.getUTCDate()) +
    'T' + pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes())
  );
}

/** 把 datetime-local 的值按北京时间解释成 UTC 毫秒；格式不对返回 NaN */
export function fromBjInput(v: string): number {
  const parts = v.split('T');
  if (parts.length !== 2) return Number.NaN;
  const d = parts[0].split('-').map(Number);
  const t = parts[1].split(':').map(Number);
  if (d.length !== 3 || t.length < 2) return Number.NaN;
  const nums = [d[0], d[1], d[2], t[0], t[1]];
  if (!nums.every(Number.isFinite)) return Number.NaN;
  return Date.UTC(d[0], d[1] - 1, d[2], t[0], t[1]) - BJ_OFFSET_MS;
}

/** 角度格式化 */
export function deg(x: number | null | undefined, n = 2): string {
  if (x === null || x === undefined || !Number.isFinite(x)) return '—';
  return x.toFixed(n);
}

/** 带正负号的角度格式化 */
export function fmtSignedDeg(x: number | null | undefined, n = 2): string {
  if (x === null || x === undefined || !Number.isFinite(x)) return '—';
  const sign = x > 0 ? '+' : '';
  return sign + x.toFixed(n);
}

/** 对向方位角（用于计算「坐 X 向 Y」） */
export function oppositeBearing(bearingDeg: number): number {
  let b = (bearingDeg + 180) % 360;
  if (b < 0) b += 360;
  return b;
}

/** 触发浏览器下载 */
export function downloadJson(filename: string, text: string): void {
  const blob = new Blob([text], { type: 'application/json;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}
