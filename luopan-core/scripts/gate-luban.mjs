// 鲁班尺 / 丁兰尺门禁：本引擎（src/luban/luban.ts）自检。
//
// 说明：鲁班尺、丁兰尺没有权威数字化基准可对拍，其刻度名出自公有领域古籍与民间通行整理本，
// 各通行本在小格名的字面与排序上略有出入。因此本门禁查的是：
//   刻度表完整性、尺段展开自洽（连续无缝铺满循环）、长度→落格换算正确、
//   口诀表逐条核对（与本项目登记的通行本一致）、以及手工核对的冻结锚点作回归护栏。
//
// 本门禁另有一条合规检查：模块不得输出任何吉凶判定字段（刻度名只作事实回显）。
//
// 本门禁做四件事：
//   A 数据不变量：两种尺制的大格/小格数、格名唯一性、门派尺长互不相同且为正
//   B 落格自洽：刻度展开连续无缝铺满循环；扫描全尺长度，换算结果与展开表逐一一致；换门派结果随之改变
//   C 口诀表核对：八格/三十二小格、十格/四十小格逐条与本项目登记本核对
//   D 冻结锚点：手工核对过的样例，值写死；实现一旦改动即失败
//
// 判定型：任一不通过即 process.exit(1)。
//
// 用法：node scripts/gate-luban.mjs
import {
  RULERS, LUBAN_RULER, DINGLAN_RULER, DEFAULT_RULER,
  rulerDefinition, rulerScale, lubanMeasure,
} from '../src/luban/luban.ts';

const failures = [];
function check(name, pass, detail) {
  console.log((pass ? '  PASS  ' : '  FAIL  ') + name);
  console.log('        ' + detail);
  if (!pass) failures.push(name + '：' + detail);
}

const EPS = 1e-9;

// --------------------------------------------------------------------------
// A. 数据不变量
// --------------------------------------------------------------------------
{
  const bad = [];
  // 两种尺制、默认尺制存在
  if (RULERS.length !== 2) bad.push('尺制数 ' + RULERS.length + '，期望 2');
  if (!RULERS.some((r) => r.id === DEFAULT_RULER)) bad.push('默认尺制 ' + DEFAULT_RULER + ' 不在 RULERS 中');
  // 大格数
  if (LUBAN_RULER.segments.length !== 8) bad.push('鲁班尺大格数 ' + LUBAN_RULER.segments.length + '，期望 8');
  if (DINGLAN_RULER.segments.length !== 10) bad.push('丁兰尺大格数 ' + DINGLAN_RULER.segments.length + '，期望 10');
  for (const def of RULERS) {
    // 每大格恰 4 小格
    for (const s of def.segments) {
      if (s.subMarks.length !== 4) bad.push(def.id + ' 大格「' + s.mark + '」小格数 ' + s.subMarks.length + '，期望 4');
    }
    // 大格名唯一
    const marks = def.segments.map((s) => s.mark);
    if (new Set(marks).size !== marks.length) bad.push(def.id + ' 大格名有重复：' + marks.join(','));
    // 每大格内小格名唯一；且（大格名,小格名）组合全局唯一
    const pairSet = new Set();
    for (const s of def.segments) {
      if (new Set(s.subMarks).size !== s.subMarks.length) bad.push(def.id + ' 大格「' + s.mark + '」内小格名有重复');
      for (const sm of s.subMarks) pairSet.add(s.mark + '/' + sm);
    }
    if (pairSet.size !== def.segments.length * 4) bad.push(def.id + ' （大格名,小格名）组合有重复');
    // 门派：非空、尺长互不相同且为正、默认门派存在
    if (def.schools.length === 0) bad.push(def.id + ' 没有门派');
    const lens = def.schools.map((s) => s.lengthMm);
    if (new Set(lens).size !== lens.length) bad.push(def.id + ' 门派尺长有重复');
    if (lens.some((l) => !(l > 0))) bad.push(def.id + ' 门派尺长存在非正值');
    if (!def.schools.some((s) => s.id === def.defaultSchool)) bad.push(def.id + ' 默认门派 ' + def.defaultSchool + ' 不在 schools 中');
  }
  check(
    'A 数据不变量',
    bad.length === 0,
    bad.length === 0
      ? '鲁班尺 8 格 × 4 小格 = 32、丁兰尺 10 格 × 4 小格 = 40；格名唯一；门派尺长互不相同且为正'
      : bad.join(' | '),
  );
}

// --------------------------------------------------------------------------
// B. 落格自洽
// --------------------------------------------------------------------------
{
  const bad = [];
  let scans = 0;
  for (const def of RULERS) {
    for (const school of def.schools) {
      const scale = rulerScale(def.id, school.id);
      // B1 展开：小格数、连续无缝、覆盖 [0,length]
      if (scale.subSegmentCount !== def.segments.length * 4) bad.push(def.id + '/' + school.id + ' 小格数不符');
      if (Math.abs(scale.subSegments[0].startMm) > EPS) bad.push(def.id + '/' + school.id + ' 首小格起点非 0');
      if (Math.abs(scale.subSegments[scale.subSegments.length - 1].endMm - scale.lengthMm) > EPS) {
        bad.push(def.id + '/' + school.id + ' 末小格终点非尺长');
      }
      for (let i = 0; i < scale.subSegments.length; i++) {
        const seg = scale.subSegments[i];
        if (Math.abs((seg.endMm - seg.startMm) - scale.subSegmentMm) > EPS) bad.push(def.id + '/' + school.id + ' 小格 ' + i + ' 长度不符');
        if (i > 0 && Math.abs(seg.startMm - scale.subSegments[i - 1].endMm) > EPS) bad.push(def.id + '/' + school.id + ' 小格 ' + i + ' 与前格不连续');
        if (seg.mark !== def.segments[seg.segmentIndex].mark) bad.push(def.id + '/' + school.id + ' 小格 ' + i + ' 大格名不符');
        if (seg.subMark !== def.segments[seg.segmentIndex].subMarks[seg.subIndex]) bad.push(def.id + '/' + school.id + ' 小格 ' + i + ' 小格名不符');
      }
      // B2 扫描整数毫米：换算结果所落小格与展开表一致（边界按左闭右开）
      for (let mm = 0; mm <= scale.lengthMm; mm += 1) {
        scans += 1;
        const r = lubanMeasure(mm, { ruler: def.id, school: school.id });
        const k = Math.min(Math.max(Math.floor(r.remainderMm / scale.subSegmentMm + 1e-9), 0), scale.subSegmentCount - 1);
        const expect = scale.subSegments[k];
        if (r.hit.mark !== expect.mark || r.hit.subMark !== expect.subMark || r.hit.segmentIndex !== expect.segmentIndex || r.hit.subIndex !== expect.subIndex) {
          bad.push(def.id + '/' + school.id + ' ' + mm + 'mm 我=' + r.hit.mark + '/' + r.hit.subMark + ' 期望=' + expect.mark + '/' + expect.subMark);
          break;
        }
      }
      // B3 循环：measured + k*length 落同一格，cycleIndex 增 k
      for (const probe of [17, 123.4, 250, 399]) {
        const base = lubanMeasure(probe, { ruler: def.id, school: school.id });
        const shifted = lubanMeasure(probe + 3 * scale.lengthMm, { ruler: def.id, school: school.id });
        if (shifted.hit.mark !== base.hit.mark || shifted.hit.subMark !== base.hit.subMark) {
          bad.push(def.id + '/' + school.id + ' 循环移位后落格改变：' + probe);
        }
        if (shifted.cycles !== base.cycles + 3) bad.push(def.id + '/' + school.id + ' 循环计数不符：' + probe);
      }
    }
    // B4 换门派：同长度、换门派后尺长改变，落格随之改变（细扫 0..900mm）
    if (def.schools.length >= 2) {
      let changed = false;
      for (let mm = 0; mm <= 900; mm += 1) {
        const a = lubanMeasure(mm, { ruler: def.id, school: def.schools[0].id });
        const b = lubanMeasure(mm, { ruler: def.id, school: def.schools[1].id });
        if (a.lengthMm === b.lengthMm) { bad.push(def.id + ' 换门派尺长未变'); break; }
        if (a.hit.mark !== b.hit.mark || a.hit.subMark !== b.hit.subMark) { changed = true; break; }
      }
      if (!changed) bad.push(def.id + ' 换门派后无任何探针落格改变，门派口径疑似未生效');
    }
  }
  check(
    'B 落格自洽',
    bad.length === 0,
    bad.length === 0 ? '刻度展开连续无缝铺满循环；扫描 ' + scans + ' 个整毫米点、循环移位与换门派均自洽' : bad.join(' | '),
  );
}

// --------------------------------------------------------------------------
// C. 口诀表核对（与本项目登记的通行本一致）
// --------------------------------------------------------------------------
{
  const bad = [];
  // C1 鲁班尺八格及三十二小格
  const lubanTable = [
    ['财', ['财德', '宝库', '六合', '迎福']],
    ['病', ['退财', '公事', '牢执', '孤寡']],
    ['离', ['长库', '劫财', '官鬼', '失脱']],
    ['义', ['添丁', '益利', '贵子', '大吉']],
    ['官', ['顺科', '横财', '进益', '富贵']],
    ['劫', ['死别', '退口', '离乡', '财失']],
    ['害', ['灾至', '死绝', '病临', '口舌']],
    ['本', ['财至', '登科', '进宝', '兴旺']],
  ];
  // C2 丁兰尺十格及四十小格
  const dinglanTable = [
    ['丁', ['福星', '及第', '财旺', '登科']],
    ['害', ['口舌', '病临', '死绝', '灾至']],
    ['旺', ['天德', '喜事', '进宝', '纳福']],
    ['苦', ['失脱', '官鬼', '劫财', '无嗣']],
    ['义', ['大吉', '财旺', '益利', '天库']],
    ['官', ['富贵', '进宝', '横财', '顺科']],
    ['死', ['离乡', '死别', '退丁', '失财']],
    ['兴', ['登科', '贵子', '添丁', '兴旺']],
    ['失', ['孤寡', '牢执', '公事', '退财']],
    ['财', ['迎福', '六合', '进宝', '财德']],
  ];
  const cmp = (label, gotSegs, wantTable) => {
    if (gotSegs.length !== wantTable.length) { bad.push(label + ' 格数 ' + gotSegs.length + ' 期望 ' + wantTable.length); return; }
    for (let i = 0; i < wantTable.length; i++) {
      if (gotSegs[i].mark !== wantTable[i][0]) bad.push(label + ' 第' + i + '格 我=' + gotSegs[i].mark + ' 期望=' + wantTable[i][0]);
      if (gotSegs[i].subMarks.join('/') !== wantTable[i][1].join('/')) {
        bad.push(label + ' 「' + wantTable[i][0] + '」小格 我=' + gotSegs[i].subMarks.join('/') + ' 期望=' + wantTable[i][1].join('/'));
      }
    }
  };
  cmp('鲁班尺', LUBAN_RULER.segments, lubanTable);
  cmp('丁兰尺', DINGLAN_RULER.segments, dinglanTable);
  // C3 门派尺长与本项目登记值一致
  const lubanLens = LUBAN_RULER.schools.map((s) => s.lengthMm).join(',');
  if (lubanLens !== '460.8,429,504') bad.push('鲁班尺门派尺长 我=' + lubanLens + ' 期望=460.8,429,504');
  const dinglanLens = DINGLAN_RULER.schools.map((s) => s.lengthMm).join(',');
  if (dinglanLens !== '387.8,390') bad.push('丁兰尺门派尺长 我=' + dinglanLens + ' 期望=387.8,390');
  check(
    'C 口诀表核对',
    bad.length === 0,
    bad.length === 0 ? '鲁班尺 8 格 32 小格、丁兰尺 10 格 40 小格、门派尺长逐条一致' : bad.join(' | '),
  );
}

// --------------------------------------------------------------------------
// D. 冻结锚点（人工核对，值写死）
// --------------------------------------------------------------------------
{
  const bad = [];
  const hit = (mm, ruler, school) => {
    const r = lubanMeasure(mm, { ruler, school });
    return r.hit.mark + '/' + r.hit.subMark + '/cyc' + r.cycles;
  };

  // D1 鲁班尺·460.8mm 门派
  if (hit(460.8, 'luban', 'zheng-ying-460.8') !== '财/财德/cyc1') {
    bad.push('鲁班尺 460.8 门派 460.8mm 我=' + hit(460.8, 'luban', 'zheng-ying-460.8') + ' 期望=财/财德/cyc1');
  }
  if (hit(500, 'luban', 'zheng-ying-460.8') !== '财/六合/cyc1') {
    bad.push('鲁班尺 460.8 门派 500mm 我=' + hit(500, 'luban', 'zheng-ying-460.8') + ' 期望=财/六合/cyc1');
  }
  if (hit(1080, 'luban', 'zheng-ying-460.8') !== '离/失脱/cyc2') {
    bad.push('鲁班尺 460.8 门派 1080mm 我=' + hit(1080, 'luban', 'zheng-ying-460.8') + ' 期望=离/失脱/cyc2');
  }
  // D2 鲁班尺·429mm 门派
  if (hit(1080, 'luban', 'modern-429') !== '官/顺科/cyc2') {
    bad.push('鲁班尺 429 门派 1080mm 我=' + hit(1080, 'luban', 'modern-429') + ' 期望=官/顺科/cyc2');
  }
  if (hit(810, 'luban', 'modern-429') !== '本/财至/cyc1') {
    bad.push('鲁班尺 429 门派 810mm 我=' + hit(810, 'luban', 'modern-429') + ' 期望=本/财至/cyc1');
  }
  // D3 丁兰尺·390mm 门派
  if (hit(39, 'dinglan', 'common-390') !== '害/口舌/cyc0') {
    bad.push('丁兰尺 390 门派 39mm 我=' + hit(39, 'dinglan', 'common-390') + ' 期望=害/口舌/cyc0');
  }
  if (hit(1000, 'dinglan', 'common-390') !== '官/横财/cyc2') {
    bad.push('丁兰尺 390 门派 1000mm 我=' + hit(1000, 'dinglan', 'common-390') + ' 期望=官/横财/cyc2');
  }
  // D4 丁兰尺·387.8mm 门派：整尺回到起点
  if (hit(387.8, 'dinglan', 'tai-chi-387.8') !== '丁/福星/cyc1') {
    bad.push('丁兰尺 387.8 门派 387.8mm 我=' + hit(387.8, 'dinglan', 'tai-chi-387.8') + ' 期望=丁/福星/cyc1');
  }
  // D5 默认口径：不传 ruler/school 时为鲁班尺默认门派
  {
    const r = lubanMeasure(500);
    if (r.ruler !== 'luban' || r.school !== 'modern-429') bad.push('默认口径 我=' + r.ruler + '/' + r.school + ' 期望=luban/modern-429');
  }
  // D6 回显：conventions 必须含门派与尺长，且与结果一致
  {
    const r = lubanMeasure(700, { ruler: 'dinglan', school: 'common-390' });
    const c = r.conventions;
    if (c.ruler !== 'dinglan' || c.school !== 'common-390' || c.lengthMm !== 390) {
      bad.push('conventions 回显 我=' + JSON.stringify([c.ruler, c.school, c.lengthMm]) + ' 期望=dinglan/common-390/390');
    }
    if (c.scope === undefined || String(c.scope).length === 0) bad.push('conventions.scope 缺失');
  }
  check('D 冻结锚点', bad.length === 0, bad.length === 0 ? '10 组锚点（鲁班尺×5、丁兰尺×3、默认口径×1、回显×1）全部命中' : bad.join(' | '));
}

// --------------------------------------------------------------------------
// E. 合规：不得输出吉凶判定字段
// --------------------------------------------------------------------------
{
  const r = lubanMeasure(500, { ruler: 'luban', school: 'modern-429' });
  const banned = ['吉凶', '吉', '凶', '运势', '预测', '改运', '转运', '命理', '占卜', 'auspicious', 'ominous', 'lucky', 'fortune', 'verdict'];
  // 只查键名（刻度名作为值出现是尺制事实，不算判定）
  const keys = [];
  const walk = (v, depth) => {
    if (depth > 8 || v === null || typeof v !== 'object') return;
    if (Array.isArray(v)) { v.forEach((x) => walk(x, depth + 1)); return; }
    for (const k of Object.keys(v)) { keys.push(k); walk(v[k], depth + 1); }
  };
  walk(r.conventions, 0);
  walk(r.hit, 0);
  const leaked = keys.filter((k) => banned.some((b) => k.toLowerCase().includes(b.toLowerCase())));
  check('E 无吉凶判定字段', leaked.length === 0, leaked.length === 0 ? '结果键名 ' + keys.length + ' 个，无任何吉凶判定字段（刻度名只作事实回显）' : '命中：' + leaked.join('、'));
}

console.log('');
console.log(failures.length === 0 ? '门禁通过' : '门禁未通过 ' + failures.length + ' 项');
if (failures.length > 0) {
  for (const f of failures) console.log('未通过：' + f);
  process.exit(1);
}
