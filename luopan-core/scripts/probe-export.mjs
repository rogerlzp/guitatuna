import { utcMsToJd, jdUtcToJde, J2000 } from '../src/astro/time.ts';
import { bazi } from '../src/cal/ganzhi.ts';
import { lunarDateFromUtc } from '../src/cal/lunar.ts';
import { solarTermsForYear } from '../src/astro/solar-terms.ts';
import { sunTimes } from '../src/astro/horizontal.ts';
import { moonPhaseAt } from '../src/astro/moon.ts';
import { mansionOfRa, mansionExtentsAt } from '../src/astro/mansions.ts';
import { luopanReading } from '../src/compass/luopan.ts';
import {
  canonicalJson, validateExport, redactExport,
  exportBazi, exportLunarDate, exportSolarTerms, exportSunTimes,
  exportMoonPhase, exportMansion, exportMansionExtents, exportCompassReading,
  PROVENANCE,
} from '../src/export/index.ts';

const T = Date.UTC(2026, 5, 15, 6, 30, 0);
const cases = [];

const b = bazi(T, 121.47, { timeBase: 'beijing' });
cases.push(['bazi', exportBazi(b, { containsPersonalData: true, fields: { birthUtcMs: T, birthLongitude: 121.47, birthPlaceName: '上海' } }, T)]);

const l = lunarDateFromUtc(T);
cases.push(['lunar-date', exportLunarDate(l, { containsPersonalData: false, fields: { utcMs: T } }, T)]);

const terms = solarTermsForYear(2026);
cases.push(['solar-terms', exportSolarTerms(terms, 2026, { containsPersonalData: false, fields: { year: 2026 } }, T)]);

const st = sunTimes(2026, 6, 15, 31.23, 121.47);
cases.push(['sun-times', exportSunTimes(st, { containsPersonalData: false, fields: { year: 2026, month: 6, day: 15, latitude: 31.23, longitude: 121.47 } }, T)]);

const jde = jdUtcToJde(utcMsToJd(T)).jde;
cases.push(['moon-phase', exportMoonPhase(moonPhaseAt(jde), { containsPersonalData: false, fields: { jde } }, T)]);

cases.push(['mansion', exportMansion(mansionOfRa(83.784488, J2000, { frame: 'mean' }), { containsPersonalData: false, fields: { raDeg: 83.784488, epochJde: J2000 } }, T)]);
cases.push(['mansion-extents', exportMansionExtents(mansionExtentsAt(J2000, { frame: 'mean' }), { containsPersonalData: false, fields: { epochJde: J2000 } }, T)]);

const lr = luopanReading(45, 31.23, 121.47, T);
cases.push(['compass-reading', exportCompassReading(lr, { containsPersonalData: false, fields: { magneticBearing: 45, latitude: 31.23, longitude: 121.47 } }, T)]);

let bad = 0;
for (const [name, env] of cases) {
  const v = validateExport(env);
  const json = canonicalJson(env);
  const round = validateExport(JSON.parse(json));
  const unverified = env.provenance.filter((p) => p.commercialUse === 'unverified').map((p) => p.id);
  console.log(name.padEnd(18) + ' 校验=' + (v.ok ? 'OK' : 'FAIL') + ' 往返=' + (round.ok ? 'OK' : 'FAIL') +
    ' 字节=' + json.length + ' ΔT适用=' + env.deltaT.applicable + ' 全可靠=' + env.deltaT.allReliable +
    ' 条目=' + env.deltaT.entries.length + ' 来源=' + env.provenance.length +
    ' 未核许可=' + (unverified.length ? unverified.join(',') : '-'));
  if (!v.ok) { bad++; for (const e of v.errors) console.log('    ! ' + e); }
  if (!round.ok) { bad++; for (const e of round.errors) console.log('    ! 往返 ' + e); }
}

console.log('');
console.log('PROVENANCE 登记条目 ' + Object.keys(PROVENANCE).length + ' 个；其中未核许可 ' +
  Object.values(PROVENANCE).filter((p) => p.commercialUse === 'unverified').length + ' 个，不可商用 ' +
  Object.values(PROVENANCE).filter((p) => p.commercialUse === 'not-cleared').length + ' 个');

// 脱敏行为
const baziEnv = cases[0][1];
try {
  redactExport(baziEnv);
  console.log('脱敏：未确认时竟然没抛错 —— 不对');
  bad++;
} catch (e) {
  console.log('脱敏：八字未确认时正确抛错 -> ' + e.message.slice(0, 40) + '…');
}
const red = redactExport(baziEnv, { acknowledgeQuasiIdentifying: true });
console.log('脱敏：确认后 redacted=' + red.redacted + ' input.出生地=' + JSON.stringify(red.input.fields.birthPlaceName) +
  ' containsPersonalData=' + red.input.containsPersonalData);
console.log('  脱敏后校验=' + (validateExport(red).ok ? 'OK' : 'FAIL'));

const moonEnv = cases[4][1];
const redMoon = redactExport(moonEnv);
console.log('脱敏：月相（无个人信息）redacted=' + redMoon.redacted + ' containsPersonalData=' + redMoon.input.containsPersonalData);

// 确定性
const a1 = canonicalJson(exportLunarDate(l, { containsPersonalData: false, fields: { utcMs: T } }, T));
const a2 = canonicalJson(exportLunarDate(l, { containsPersonalData: false, fields: { utcMs: T } }, T));
console.log('确定性：两次导出逐字节相同 = ' + (a1 === a2));

console.log('');
console.log(bad === 0 ? '全部通过' : '有 ' + bad + ' 处问题');