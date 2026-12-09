// 风水结合门禁：方位几何层 + 环境测量层的**不变量**核对。
//
// 本门禁不评断吉凶，只查「可机械核对的那一半」在实现里是否自洽、口径是否冻住：
//   A 扇区结构自洽：八宫 45°、二十四山 15°，中心与顺序与 compass/luopan.ts 一致
//   B 归属边界「起含止不含」：分界点归入顺时针的一侧，且与 palaceOf/mountainOf 一致
//   C 形心立极与锚点归属：正东西南北落对宫，退化多边形退回算术平均，旋转口径生效
//   D 大游年歌作不变量：八条口诀逐宫核对（与实现内嵌表独立重抄）
//   E 宅卦与命卦锚点：坐山定宅卦；命卦年数字根法逐年男退女进
//   F 三元九运锚点：1864 起一运、每运 20 年、2024 起九运、循环
//   G 洛书飞泊：五入中顺飞 = 元旦盘；顺逆互为反序；逐宫差 ±1
//   H 三元龙阴阳顺逆与玄空下卦排盘：山/向星入中、五黄入中不下判
//   I 太阳轨迹与 sunTimes 一致：昼长、极区、方位角范围
//   J 术语史完整：词条字段非空、分类受限、未知 id 抛错
//   K 环境-行为解释层：只出强/中证据、提示带「可能/可考虑」措辞、朝向分类起含止不含、边界声明
//
// 判定型：任何一项不通过即 process.exit(1)。
//
// 用法：node scripts/gate-fengshui.mjs
import { isDeepStrictEqual } from 'node:util';
import {
  EIGHT_PALACES,
  TWENTY_FOUR_MOUNTAINS,
  mountainOf,
  palaceOf,
  normalizeBearing,
} from '../src/compass/luopan.ts';
import { sunTimes } from '../src/astro/horizontal.ts';
import { sunPath } from '../src/geo/sun-path.ts';
import { environmentNotes } from '../src/fengshui/environment.ts';
import {
  floorPlanSectors,
  planPolygonCentroid,
  anchorSectors,
} from '../src/fengshui/sectors.ts';
import {
  DAYOUNIAN_SONG,
  youNianOf,
  zhaiGua,
  mingGua,
  palaceGroup,
} from '../src/fengshui/bazhai.ts';
import {
  yuanYunOfYear,
  flyPlate,
  YUANDAN_PLATE,
  FLY_ORDER,
  LUOSHU_PALACE_NAME,
  mountainLong,
  dragonYinYang,
  xuanKongChart,
} from '../src/fengshui/xuankong.ts';
import {
  FENGSHUI_GLOSSARY,
  glossaryEntry,
  glossaryByCategory,
} from '../src/fengshui/glossary.ts';

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

// ---------------------------------------------------------------------------
// A. 扇区结构自洽
// ---------------------------------------------------------------------------
{
  const bad = [];
  const sectors = floorPlanSectors([{ x: 0, y: 0 }, { x: 10, y: 0 }, { x: 10, y: 8 }, { x: 0, y: 8 }]);
  if (sectors.palaces.length !== 8) bad.push('八宫应为 8 个，实际 ' + sectors.palaces.length);
  if (sectors.mountains.length !== 24) bad.push('二十四山应为 24 个，实际 ' + sectors.mountains.length);
  sectors.palaces.forEach((s, i) => {
    if (s.name !== EIGHT_PALACES[i]) bad.push('八宫 ' + i + ' 名应为 ' + EIGHT_PALACES[i] + '，实际 ' + s.name);
    if (s.bearingDeg !== i * 45) bad.push('八宫 ' + s.name + ' 中心应为 ' + i * 45 + '，实际 ' + s.bearingDeg);
    if (s.halfWidthDeg !== 22.5) bad.push('八宫 ' + s.name + ' 半宽应为 22.5，实际 ' + s.halfWidthDeg);
  });
  sectors.mountains.forEach((s, i) => {
    if (s.name !== TWENTY_FOUR_MOUNTAINS[i]) bad.push('山 ' + i + ' 名应为 ' + TWENTY_FOUR_MOUNTAINS[i] + '，实际 ' + s.name);
    if (s.bearingDeg !== i * 15) bad.push('山 ' + s.name + ' 中心应为 ' + i * 15 + '，实际 ' + s.bearingDeg);
    if (s.halfWidthDeg !== 7.5) bad.push('山 ' + s.name + ' 半宽应为 7.5，实际 ' + s.halfWidthDeg);
  });
  // 覆盖：半宽之和恰为 360°
  const covP = sectors.palaces.reduce((a, s) => a + s.halfWidthDeg * 2, 0);
  const covM = sectors.mountains.reduce((a, s) => a + s.halfWidthDeg * 2, 0);
  if (covP !== 360) bad.push('八宫覆盖应为 360°，实际 ' + covP);
  if (covM !== 360) bad.push('二十四山覆盖应为 360°，实际 ' + covM);
  // 旋转口径：planBearingDeg = bearingDeg − northBearingDeg
  const rotated = floorPlanSectors([{ x: 0, y: 0 }, { x: 10, y: 0 }, { x: 10, y: 8 }, { x: 0, y: 8 }], { northBearingDeg: 30 });
  rotated.palaces.forEach((s, i) => {
    if (s.planBearingDeg !== normalizeBearing(i * 45 - 30)) bad.push('旋转后八宫 ' + s.name + ' 图面角不符');
  });
  check('A 扇区结构自洽', bad.length === 0, bad.length === 0 ? '八宫 8×45°、二十四山 24×15°，中心与顺序同 luopan.ts，图面角按 northBearingDeg 旋转' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// B. 归属边界「起含止不含」
// ---------------------------------------------------------------------------
{
  const bad = [];
  // 分界点：22.5° 应归顺时针一侧的艮（index 1），其前一瞬归坎（index 0）
  const cases = [
    [22.5, 1, '艮'],
    [22.4999, 0, '坎'],
    [45, 1, '艮'],
    [90, 2, '震'],
    [337.5, 0, '坎'],
    [337.4999, 7, '乾'],
  ];
  for (const [b, idx, name] of cases) {
    const p = palaceOf(b);
    if (p.index !== idx || p.name !== name) bad.push('palaceOf(' + b + ') 应为 ' + name + '(' + idx + ')，实际 ' + p.name + '(' + p.index + ')');
  }
  const mCases = [
    [7.5, 1, '癸'],
    [7.4999, 0, '子'],
    [15, 1, '癸'],
    [352.5, 0, '子'],
  ];
  for (const [b, idx, name] of mCases) {
    const m = mountainOf(b);
    if (m.index !== idx || m.name !== name) bad.push('mountainOf(' + b + ') 应为 ' + name + '(' + idx + ')，实际 ' + m.name + '(' + m.index + ')');
  }
  // 全域扫描：扇区「起含止不含」的定义与 palaceOf/mountainOf 同解，且中心距不超过半宽
  for (let b = 0; b < 360; b += 0.5) {
    const p = palaceOf(b);
    if (p.index !== Math.floor(((b + 22.5) % 360) / 45)) bad.push('palaceOf 与 floor 口径在 ' + b + ' 处不符');
    if (mountainOf(b).index !== Math.floor(((b + 7.5) % 360) / 15)) bad.push('mountainOf 与 floor 口径在 ' + b + ' 处不符');
    let dd = (((b - p.center) % 360) + 360) % 360;
    if (dd > 180) dd -= 360;
    if (Math.abs(dd) > 22.5 + 1e-9) bad.push('palaceOf(' + b + ') 中心距超过 22.5°');
  }
  check('B 归属边界起含止不含', bad.length === 0, bad.length === 0 ? '分界点归顺时针一侧；全 0~360° 扫描与 floor 口径一致' : bad.slice(0, 5).join(' | '));
}

// ---------------------------------------------------------------------------
// C. 形心立极与锚点归属
// ---------------------------------------------------------------------------
{
  const bad = [];
  const square = [{ x: 0, y: 0 }, { x: 10, y: 0 }, { x: 10, y: 8 }, { x: 0, y: 8 }];
  const sectors = floorPlanSectors(square, { northBearingDeg: 0 });
  const c = planPolygonCentroid(square);
  if (Math.abs(c.x - 5) > 1e-9 || Math.abs(c.y - 4) > 1e-9) bad.push('矩形形心应为 (5,4)，实际 (' + c.x + ',' + c.y + ')');
  if (sectors.origin.x !== 5 || sectors.origin.y !== 4) bad.push('立极点未取形心');

  // 正东西南北
  const anchors = anchorSectors(
    [
      { label: '北', at: { x: 5, y: 14 } },
      { label: '东', at: { x: 15, y: 4 } },
      { label: '南', at: { x: 5, y: -6 } },
      { label: '西', at: { x: -5, y: 4 } },
    ],
    sectors,
  );
  const want = [
    ['北', 0, '坎', '子'],
    ['东', 90, '震', '卯'],
    ['南', 180, '离', '午'],
    ['西', 270, '兑', '酉'],
  ];
  for (let i = 0; i < 4; i++) {
    const a = anchors[i];
    const [label, bearing, palace, mountain] = want[i];
    if (label !== a.label) bad.push('锚点顺序错：' + a.label);
    if (Math.abs(a.bearingDeg - bearing) > 1e-6) bad.push(label + ' 方位应为 ' + bearing + '，实际 ' + a.bearingDeg);
    if (a.palace !== palace) bad.push(label + ' 应归 ' + palace + '宫，实际 ' + a.palace);
    if (a.mountain !== mountain) bad.push(label + ' 应属 ' + mountain + '山，实际 ' + a.mountain);
  }
  if (Math.abs(anchors[1].distanceM - 10) > 1e-9) bad.push('东锚点距中心应为 10 m，实际 ' + anchors[1].distanceM);

  // 退化多边形（共线）退回算术平均
  const degen = planPolygonCentroid([{ x: 0, y: 0 }, { x: 1, y: 0 }, { x: 2, y: 0 }]);
  if (Math.abs(degen.x - 1) > 1e-9 || Math.abs(degen.y - 0) > 1e-9) bad.push('退化多边形应退回算术平均 (1,0)，实际 (' + degen.x + ',' + degen.y + ')');

  // 旋转口径：图面 +Y 指向真北 +90° 时，正上方锚点应落东宫
  const rot = floorPlanSectors(square, { northBearingDeg: 90 });
  const aRot = anchorSectors([{ label: '上', at: { x: 5, y: 14 } }], rot)[0];
  if (aRot.palace !== '震') bad.push('northBearingDeg=90 时正上方应归震宫，实际 ' + aRot.palace);
  check('C 形心立极与锚点归属', bad.length === 0, bad.length === 0 ? '形心、四正四方归属、距离、退化退回、旋转口径全部自洽' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// D. 大游年歌作不变量（与实现内嵌表独立重抄）
// ---------------------------------------------------------------------------
{
  const bad = [];
  // 口诀原字面（八宅明镜通行本）：乾六天五祸绝延生、坎五天生延绝祸六、艮六绝祸生延天五、
  // 震延生祸绝五天六、巽天五六祸生绝延、离六五绝延祸生天、坤天延绝生祸五六、兑生祸延绝六五天
  const SONG = {
    乾: ['六煞', '天医', '五鬼', '祸害', '绝命', '延年', '生气'],
    坎: ['五鬼', '天医', '生气', '延年', '绝命', '祸害', '六煞'],
    艮: ['六煞', '绝命', '祸害', '生气', '延年', '天医', '五鬼'],
    震: ['延年', '生气', '祸害', '绝命', '五鬼', '天医', '六煞'],
    巽: ['天医', '五鬼', '六煞', '祸害', '生气', '绝命', '延年'],
    离: ['六煞', '五鬼', '绝命', '延年', '祸害', '生气', '天医'],
    坤: ['天医', '延年', '绝命', '生气', '祸害', '五鬼', '六煞'],
    兑: ['生气', '祸害', '延年', '绝命', '六煞', '五鬼', '天医'],
  };
  for (const gua of EIGHT_PALACES) {
    if (!isDeepStrictEqual([...(DAYOUNIAN_SONG[gua] ?? [])], SONG[gua])) {
      bad.push(gua + ' 内嵌口诀与独立重抄不符');
    }
    const entries = youNianOf(gua);
    const fi = EIGHT_PALACES.indexOf(gua);
    if (entries.length !== 8) bad.push(gua + ' 游年应为 8 宫，实际 ' + entries.length);
    for (let j = 0; j < 8; j++) {
      const idx = (fi + j) % 8;
      const wantStar = j === 0 ? '伏位' : SONG[gua][j - 1];
      const e = entries[j];
      if (e.palace !== EIGHT_PALACES[idx]) bad.push(gua + ' 第 ' + j + ' 宫应为 ' + EIGHT_PALACES[idx] + '，实际 ' + e.palace);
      if (e.star !== wantStar) bad.push(gua + ' 之 ' + e.palace + ' 应为 ' + wantStar + '，实际 ' + e.star);
      if (e.palaceIndex !== idx) bad.push(gua + ' 之 ' + e.palace + ' palaceIndex 不符');
      if (e.bearingDeg !== idx * 45) bad.push(gua + ' 之 ' + e.palace + ' 中心角不符');
    }
    if (entries.filter((e) => e.star === '伏位').length !== 1) bad.push(gua + ' 应恰有一个伏位宫');
  }
  check('D 大游年歌不变量', bad.length === 0, bad.length === 0 ? '八条口诀逐宫核对一致，伏位宫唯一且在伏位卦' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// E. 宅卦与命卦锚点
// ---------------------------------------------------------------------------
{
  const bad = [];
  // 宅卦：坐山定卦
  const z0 = zhaiGua(0);
  if (z0.palace !== '坎' || z0.facingBearingDeg !== 180 || z0.sittingMountain !== '子' || z0.group !== 'east') {
    bad.push('坐子（0°）应为坎宅、向午（180°）、东四，实际 ' + z0.palace + '/' + z0.facingBearingDeg + '/' + z0.sittingMountain + '/' + z0.group);
  }
  const z45 = zhaiGua(45);
  if (z45.palace !== '艮' || z45.group !== 'west' || z45.sittingMountain !== '艮') {
    bad.push('坐艮（45°）应为艮宅、西四，实际 ' + z45.palace + '/' + z45.group);
  }
  const z90 = zhaiGua(90);
  if (z90.palace !== '震' || z90.sittingMountain !== '卯' || z90.group !== 'east') {
    bad.push('坐卯（90°）应为震宅、东四，实际 ' + z90.palace + '/' + z90.sittingMountain);
  }
  // 命组
  if (palaceGroup('坎') !== 'east' || palaceGroup('乾') !== 'west') bad.push('东西四命分组不符');

  // 命卦锚点：男 11−数字根、女 数字根+4，5 男寄坤女寄艮
  const ming = [
    [1984, 'male', '兑'],
    [1962, 'male', '坤'],
    [1993, 'male', '兑'],
    [2024, 'male', '震'],
    [1984, 'female', '艮'],
    [2024, 'female', '震'],
    [1950, 'male', '坤'], // 数字根 6 -> 11−6=5 -> 男寄坤
    [1999, 'female', '艮'], // 数字根 1 -> 1+4=5 -> 女寄艮
  ];
  for (const [year, gender, want] of ming) {
    const g = mingGua(year, gender);
    if (g.palace !== want) bad.push(year + ' 年 ' + gender + ' 命卦应为 ' + want + '，实际 ' + g.palace);
  }
  if (mingGua(1950, 'male').viaFive !== true) bad.push('1950 男应经五黄寄坤');
  if (mingGua(1999, 'female').viaFive !== true) bad.push('1999 女应经五黄寄艮');
  if (mingGua(1984, 'male').viaFive !== false) bad.push('1984 男不应经五黄');
  check('E 宅卦与命卦锚点', bad.length === 0, bad.length === 0 ? '坐山定宅卦、东西四命、年数字根法 8 个锚点与五黄寄宫全部相符' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// F. 三元九运锚点
// ---------------------------------------------------------------------------
{
  const bad = [];
  const cases = [
    [1864, 1, 1864, 1883, 'upper'],
    [1883, 1, 1864, 1883, 'upper'],
    [1884, 2, 1884, 1903, 'upper'],
    [2023, 8, 2004, 2023, 'lower'],
    [2024, 9, 2024, 2043, 'lower'],
    [2043, 9, 2024, 2043, 'lower'],
    [2044, 1, 2044, 2063, 'upper'],
  ];
  for (const [year, num, start, end, yuan] of cases) {
    const y = yuanYunOfYear(year);
    if (y.number !== num) bad.push(year + ' 年应为 ' + num + ' 运，实际 ' + y.number);
    if (y.startYear !== start || y.endYear !== end) bad.push(year + ' 年运期应为 ' + start + '-' + end + '，实际 ' + y.startYear + '-' + y.endYear);
    if (y.yuan !== yuan) bad.push(year + ' 年三元应为 ' + yuan + '，实际 ' + y.yuan);
  }
  check('F 三元九运锚点', bad.length === 0, bad.length === 0 ? '1864 起一运、每运 20 年、2024 起九运、2044 复起一运，三元分类正确' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// G. 洛书飞泊
// ---------------------------------------------------------------------------
{
  const bad = [];
  // 五入中顺飞 = 元旦盘
  if (!isDeepStrictEqual(flyPlate(5, true), YUANDAN_PLATE)) bad.push('五入中顺飞应等于元旦盘');
  const wantYuandan = { 中: 5, 乾: 6, 兑: 7, 艮: 8, 离: 9, 坎: 1, 坤: 2, 震: 3, 巽: 4 };
  for (const k of FLY_ORDER) {
    if (YUANDAN_PLATE[k] !== wantYuandan[k]) bad.push('元旦盘 ' + k + ' 应为 ' + wantYuandan[k] + '，实际 ' + YUANDAN_PLATE[k]);
  }
  // 飞泊路线固定
  if (!isDeepStrictEqual([...FLY_ORDER], ['中', '乾', '兑', '艮', '离', '坎', '坤', '震', '巽'])) bad.push('飞泊路线被改动');
  // 顺飞沿路线逐宫 +1（mod 9）、逆飞逐宫 −1（mod 9），两者中宫同为入中之数
  for (let c = 1; c <= 9; c++) {
    const fwd = flyPlate(c, true);
    const bwd = flyPlate(c, false);
    for (let i = 0; i < FLY_ORDER.length - 1; i++) {
      const a = fwd[FLY_ORDER[i]];
      const b2 = fwd[FLY_ORDER[i + 1]];
      if (((b2 - a - 1) % 9 + 9) % 9 !== 0) bad.push('center=' + c + ' 顺飞在 ' + FLY_ORDER[i] + '->' + FLY_ORDER[i + 1] + ' 步进不为 +1');
      const p1 = bwd[FLY_ORDER[i]];
      const p2 = bwd[FLY_ORDER[i + 1]];
      if (((p2 - p1 + 1) % 9 + 9) % 9 !== 0) bad.push('center=' + c + ' 逆飞在 ' + FLY_ORDER[i] + '->' + FLY_ORDER[i + 1] + ' 步进不为 −1');
    }
    if (fwd['中'] !== c) bad.push('center=' + c + ' 中宫顺飞应为 ' + c);
    if (bwd['中'] !== c) bad.push('center=' + c + ' 中宫逆飞应为 ' + c);
  }
  // 洛书数 -> 宫名
  for (const [n, name] of [[1, '坎'], [2, '坤'], [3, '震'], [4, '巽'], [5, '中'], [6, '乾'], [7, '兑'], [8, '艮'], [9, '离']]) {
    if (LUOSHU_PALACE_NAME[n] !== name) bad.push('洛书 ' + n + ' 应为 ' + name);
  }
  check('G 洛书飞泊', bad.length === 0, bad.length === 0 ? '元旦盘=五入中顺飞；顺飞逐宫 +1、逆飞逐宫 −1（mod 9）；洛书本位相符' : bad.slice(0, 5).join(' | '));
}

// ---------------------------------------------------------------------------
// H. 三元龙阴阳顺逆与玄空下卦排盘
// ---------------------------------------------------------------------------
{
  const bad = [];
  // 三元龙：四正卦地元阳、天/人元阴；四维卦地元阴、天/人元阳
  const longs = [
    ['坎', '地元', true], ['坎', '天元', false], ['坎', '人元', false],
    ['震', '地元', true], ['震', '天元', false],
    ['乾', '地元', false], ['乾', '天元', true], ['乾', '人元', true],
    ['巽', '地元', false], ['巽', '人元', true],
  ];
  for (const [gua, long, yy] of longs) {
    if (dragonYinYang(gua, long) !== yy) bad.push(gua + long + ' 阴阳应为 ' + yy);
  }
  // 山 -> 卦与三元龙
  const mls = [['子', '坎', '天元'], ['壬', '坎', '地元'], ['癸', '坎', '人元'], ['艮', '艮', '天元'], ['戌', '乾', '地元']];
  for (const [m, gua, long] of mls) {
    const info = mountainLong(m);
    if (info === null || info.gua !== gua || info.long !== long) bad.push(m + ' 山应属 ' + gua + gua + long);
  }

  // 玄空下卦：2004 八运，坐子向午
  const chart = xuanKongChart(0, 2004);
  if (chart.yun.number !== 8) bad.push('2004 应为八运');
  if (!isDeepStrictEqual(chart.yunPlate, flyPlate(8, true))) bad.push('运盘应为八入中顺飞');
  // 坐子（坎宫）运星 = yunPlate[坎] = 4，本位卦巽（四维）天元阳 -> 顺飞
  if (chart.mountainForward !== true) bad.push('坐子山星应顺飞，实际 ' + chart.mountainForward);
  if (!isDeepStrictEqual(chart.mountainPlate, flyPlate(4, true))) bad.push('坐子山星盘应为四入中顺飞');
  // 向午（离宫）运星 = yunPlate[离] = 3，本位卦震（四正）天元阴 -> 逆飞
  if (chart.waterForward !== false) bad.push('向午星应逆飞，实际 ' + chart.waterForward);
  if (!isDeepStrictEqual(chart.waterPlate, flyPlate(3, false))) bad.push('向午星盘应为三入中逆飞');
  // 宫表：中 + 八宫，与运盘一致
  if (chart.palaces.length !== 9) bad.push('宫表应为 9 格，实际 ' + chart.palaces.length);
  for (const p of chart.palaces) {
    if (p.yunStar !== chart.yunPlate[p.palace]) bad.push(p.palace + ' 宫运星与运盘不符');
    if (p.palace === '中' ? p.bearingDeg !== null : p.bearingDeg !== p.palaceIndex * 45) bad.push(p.palace + ' 宫中心角不符');
  }

  // 五黄入中：2026 九运，坐子（坎宫）运星 = 5 -> 山星盘不下判
  const c5 = xuanKongChart(0, 2026);
  if (c5.yun.number !== 9) bad.push('2026 应为九运');
  if (c5.mountainPlate !== null || c5.mountainForward !== null) bad.push('五黄入中时山星盘应标未定');
  if (!c5.notes.some((n) => n.includes('五黄'))) bad.push('五黄入中时应有说明');
  check('H 三元龙顺逆与玄空下卦', bad.length === 0, bad.length === 0 ? '三元龙阴阳、山卦归属、八运坐子向午山/向星顺逆、五黄入中不下判全部相符' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// I. 太阳轨迹与 sunTimes 一致
// ---------------------------------------------------------------------------
{
  const bad = [];
  const summer = sunPath(2026, 6, 15, 31.23, 121.47, { stepMinutes: 30, zoneOffsetHours: 8 });
  const winter = sunPath(2026, 12, 21, 31.23, 121.47, { stepMinutes: 30, zoneOffsetHours: 8 });
  const tSummer = sunTimes(2026, 6, 15, 31.23, 121.47, { zoneOffsetHours: 8 });
  if (summer.polarDay || summer.polarNight) bad.push('上海夏至不应为极昼极夜');
  if (summer.daylightMinutes !== tSummer.dayLengthMinutes) bad.push('夏至昼长应与 sunTimes 一致：' + summer.daylightMinutes + ' vs ' + tSummer.dayLengthMinutes);
  if (summer.samples.length !== 49) bad.push('30 分钟步长应采 49 点，实际 ' + summer.samples.length);
  if (summer.samples[0].localHour !== 0 || summer.samples[48].localHour !== 24) bad.push('采样应覆盖 0~24 时');
  let maxAlt = -Infinity;
  for (const s of summer.samples) {
    if (s.azimuthDeg < 0 || s.azimuthDeg >= 360) bad.push('方位角应落在 [0,360)，实际 ' + s.azimuthDeg);
    if (s.altitudeDeg > maxAlt) maxAlt = s.altitudeDeg;
  }
  if (summer.maxAltitudeDeg < maxAlt - 1e-9) bad.push('全天最高高度角应不低于任一采样点');
  if (summer.daylightMinutes <= winter.daylightMinutes) bad.push('北半球夏至昼长应长于冬至');
  if (summer.noonAltitudeDeg <= winter.noonAltitudeDeg) bad.push('北半球夏至正午高度角应高于冬至');
  if (summer.noonAltitudeDeg <= 0 || summer.noonAltitudeDeg >= 90) bad.push('上海夏至正午高度角应在 (0,90)，实际 ' + summer.noonAltitudeDeg);

  // 极昼极夜口径：北极点夏至为极昼、冬至为极夜
  const polarSummer = sunPath(2026, 6, 21, 89.9, 0, { stepMinutes: 60, zoneOffsetHours: 0 });
  const polarWinter = sunPath(2026, 12, 21, 89.9, 0, { stepMinutes: 60, zoneOffsetHours: 0 });
  if (polarSummer.daylightMinutes !== 1440 || polarSummer.polarDay !== true) bad.push('北极附近夏至应为极昼');
  if (polarWinter.daylightMinutes !== 0 || polarWinter.polarNight !== true) bad.push('北极附近冬至应为极夜');
  check('I 太阳轨迹与 sunTimes 一致', bad.length === 0, bad.length === 0 ? '昼长与 sunTimes 一致、采样覆盖 0~24 时、方位角范围与极昼极夜口径正确' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// J. 术语史完整
// ---------------------------------------------------------------------------
{
  const bad = [];
  if (FENGSHUI_GLOSSARY.length !== 14) bad.push('词条应为 14 条，实际 ' + FENGSHUI_GLOSSARY.length);
  const ids = new Set();
  const cats = new Set(['望气', '方位几何', '八宅', '玄空']);
  for (const e of FENGSHUI_GLOSSARY) {
    if (!e.id || !e.term || !e.summary || !e.provenance || !e.boundary) bad.push('词条字段为空：' + e.id);
    if (ids.has(e.id)) bad.push('词条 id 重复：' + e.id);
    ids.add(e.id);
    if (!cats.has(e.category)) bad.push('未知分类：' + e.category);
    // 边界必须显式声明「不做什么」
    if (!/不/.test(e.boundary)) bad.push('词条 ' + e.id + ' 的 boundary 未声明不做什么');
  }
  if (glossaryEntry('wangqi').term !== '望气') bad.push('glossaryEntry(wangqi) 不符');
  let threw = false;
  try {
    glossaryEntry('不存在的词');
  } catch {
    threw = true;
  }
  if (!threw) bad.push('未知 id 应抛错');
  const xuankong = glossaryByCategory('玄空');
  if (xuankong.length === 0 || xuankong.some((e) => e.category !== '玄空')) bad.push('glossaryByCategory 过滤不符');
  check('J 术语史完整', bad.length === 0, bad.length === 0 ? '14 条词条字段非空、id 唯一、分类受限、边界均声明不做项，未知 id 抛错' : bad.join(' | '));
}

// ---------------------------------------------------------------------------
// K. 环境-行为解释层：只出强/中证据、措辞不含断言、边界声明
// ---------------------------------------------------------------------------
{
  const bad = [];
  const sun = sunPath(2026, 6, 15, 31.23, 121.47, { stepMinutes: 60, zoneOffsetHours: 8 });

  const rep = environmentNotes({
    sunPath: sun,
    glazingBearingDeg: 270,
    room: { widthM: 3, depthM: 3 },
    occupants: 2,
  });
  if (rep.notes.length === 0) bad.push('应至少产生一条提示');

  const LEVELS = new Set(['强', '中']);
  const TOPICS = new Set(['采光', '热工', '空间']);
  const HEDGE = /可能|可考虑|有助于|或可|倾向于/;
  const ABSOLUTE = /一定|必然|肯定|绝对|保证/;
  const FORBIDDEN = /吉|凶|改运|化解|辟邪|预测|疗效|治疗|痊愈|准确率|建议/;
  const ids = new Set();
  for (const n of rep.notes) {
    if (!n.id || !n.finding || !n.mechanism || !n.implication || !n.source) bad.push('提示字段为空：' + n.id);
    if (ids.has(n.id)) bad.push('提示 id 重复：' + n.id);
    ids.add(n.id);
    if (!LEVELS.has(n.evidenceLevel)) bad.push('证据等级越界：' + n.evidenceLevel);
    if (!TOPICS.has(n.topic)) bad.push('未知主题：' + n.topic);
    if (!HEDGE.test(n.implication)) bad.push(n.id + ' 的提示缺少「可能/可考虑」类措辞');
    for (const fld of [n.finding, n.mechanism, n.implication]) {
      if (ABSOLUTE.test(fld)) bad.push(n.id + ' 含绝对化措辞');
      if (FORBIDDEN.test(fld)) bad.push(n.id + ' 含禁区词');
    }
  }

  // 西向 → 热工提示且提到遮阳
  const west = rep.notes.find((n) => n.id === 'glazing-west');
  if (!west || west.topic !== '热工' || !/遮阳/.test(west.implication)) bad.push('西向应出热工提示并提到遮阳');

  // 朝向分类「起含止不含」
  const orients = [
    [0, 'glazing-north'], [44.9, 'glazing-north'], [45, 'glazing-east'],
    [135, 'glazing-south'], [225, 'glazing-west'], [314.9, 'glazing-west'], [315, 'glazing-north'],
  ];
  for (const [b, want] of orients) {
    const r = environmentNotes({ sunPath: sun, glazingBearingDeg: b });
    const g = r.notes.find((n) => n.id.startsWith('glazing-'));
    if (!g || g.id !== want) bad.push('glazingBearingDeg=' + b + ' 应出 ' + want + '，实际 ' + (g && g.id));
  }

  // 空间：人均不足出「中」证据；人均充足不出
  const dense = environmentNotes({ sunPath: sun, room: { widthM: 3, depthM: 3 }, occupants: 2 });
  const sp = dense.notes.find((n) => n.id === 'space-density');
  if (!sp || sp.evidenceLevel !== '中' || sp.topic !== '空间') bad.push('人均不足应出「中」证据的空间提示');
  const loose = environmentNotes({ sunPath: sun, room: { widthM: 10, depthM: 12 }, occupants: 2 });
  if (loose.notes.some((n) => n.id === 'space-density')) bad.push('人均充足不应出空间提示');

  // 昼长提示恒在
  if (!rep.notes.some((n) => n.id === 'daylight')) bad.push('昼长提示应恒在');

  // 不带 glazing / room 时只出昼长提示
  const bare = environmentNotes({ sunPath: sun });
  if (bare.notes.length !== 1 || bare.notes[0].id !== 'daylight') bad.push('仅给 sunPath 时应只出昼长提示');

  // 确定性
  const rep2 = environmentNotes({
    sunPath: sun,
    glazingBearingDeg: 270,
    room: { widthM: 3, depthM: 3 },
    occupants: 2,
  });
  if (!isDeepStrictEqual(rep, rep2)) bad.push('同一输入结果不固定');

  // 口径与边界声明
  if (!rep.convention || rep.convention.length === 0) bad.push('口径缺失');
  if (!/不/.test(rep.boundary) || !/不构成|不做/.test(rep.boundary)) bad.push('边界未显式声明不做项');

  check(
    'K 环境-行为解释层',
    bad.length === 0,
    bad.length === 0
      ? '只出强/中证据、提示均带「可能/可考虑」措辞、朝向分类起含止不含、人均阈值双向、边界与口径齐备'
      : bad.slice(0, 6).join(' | '),
  );
}

console.log('');
console.log(failures.length === 0 ? '门禁全部通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}
