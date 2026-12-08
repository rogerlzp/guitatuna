// 日出日落门禁：与 USNO 官方 API 的上海 2026 全年数据比对。
// 基准口径：UTC+8，标准大气折射 -0.833 度，输出取整到分钟。
// 因此本引擎与基准的差应远小于 60 秒；超过 60 秒说明存在系统偏差。
import { readFileSync } from 'node:fs';
import { sunTimes, sunHorizontal } from '../src/astro/horizontal.ts';

const j = JSON.parse(readFileSync('test/fixtures/sunrise-sunset-2026-shanghai.json', 'utf8'));
const lat = j.location.latitude;
const lon = j.location.longitude;
const zone = 8;

function pad(n) { return String(n).padStart(2, '0'); }
function wallOf(utcMs) {
  const d = new Date(utcMs + zone * 3600000);
  return pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes());
}
function secOfDay(hhmm) {
  const [h, m] = hhmm.split(':').map(Number);
  return h * 3600 + m * 60;
}
function secOfWall(utcMs) {
  const d = new Date(utcMs + zone * 3600000);
  return d.getUTCHours() * 3600 + d.getUTCMinutes() * 60 + d.getUTCSeconds();
}

const riseDiff = [];
const setDiff = [];
const noonDiff = [];
const rows = [];
let polar = 0;

for (const day of j.days) {
  const [y, m, d] = day.date.split('-').map(Number);
  const t = sunTimes(y, m, d, lat, lon, { zoneOffsetHours: zone });
  if (t.polarDay || t.polarNight) { polar++; continue; }
  const rd = secOfWall(t.sunriseUtcMs) - secOfDay(day.sunrise);
  const sd = secOfWall(t.sunsetUtcMs) - secOfDay(day.sunset);
  const nd = secOfWall(t.solarNoonUtcMs) - secOfDay(day.solarNoon);
  riseDiff.push(rd); setDiff.push(sd); noonDiff.push(nd);
  rows.push({ date: day.date, mine: wallOf(t.sunriseUtcMs), ref: day.sunrise, rd, sd, nd, t });
}

function stats(arr, label) {
  const abs = arr.map(Math.abs);
  const max = Math.max(...abs);
  const mean = abs.reduce((a, b) => a + b, 0) / abs.length;
  const bias = arr.reduce((a, b) => a + b, 0) / arr.length;
  const within60 = abs.filter((x) => x <= 60).length;
  console.log('  ' + label + '：平均绝对差 ' + mean.toFixed(1) + ' 秒，最大 ' + max.toFixed(1) + ' 秒，平均偏差(带符号) ' + bias.toFixed(1) + ' 秒，<=60 秒 ' + within60 + ' / ' + arr.length);
}

console.log('=== 上海 2026 日出日落门禁（基准：USNO 官方 API）===');
console.log('比对 ' + rows.length + ' 天，极昼/极夜 ' + polar + ' 天');
stats(riseDiff, '日出');
stats(setDiff, '日落');
stats(noonDiff, '上中天');

const bad = rows.filter((r) => Math.abs(r.rd) > 60 || Math.abs(r.sd) > 60 || Math.abs(r.nd) > 60);
console.log('');
console.log('任一项超过 60 秒的天数：' + bad.length);
for (const r of bad.slice(0, 12)) {
  console.log('  ' + r.date + ' 日出 我=' + r.mine + ' 基准=' + r.ref + ' (' + r.rd.toFixed(0) + 's)  日落差 ' + r.sd.toFixed(0) + 's  中天差 ' + r.nd.toFixed(0) + 's');
}

console.log('');
console.log('抽查（北京时间）：');
for (const iso of ['2026-03-20', '2026-06-21', '2026-09-23', '2026-12-22']) {
  const [y, m, d] = iso.split('-').map(Number);
  const t = sunTimes(y, m, d, lat, lon, { zoneOffsetHours: zone });
  const noon = sunHorizontal(t.solarNoonUtcMs, lat, lon);
  console.log('  ' + iso + ' 日出 ' + wallOf(t.sunriseUtcMs) + ' 日落 ' + wallOf(t.sunsetUtcMs) +
    ' 昼长 ' + (t.dayLengthMinutes / 60).toFixed(2) + ' 小时  正午高度角 ' + noon.altitudeDeg.toFixed(2) + ' 度  方位 ' + noon.azimuthDeg.toFixed(2) + ' 度');
}
