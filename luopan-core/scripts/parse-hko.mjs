// 解析香港天文台「公曆與農曆日期對照表」文本文件，输出规范化 JSON。
// 用法：node scripts/parse-hko.mjs <输入目录> <输出 JSON>
// 数据来源：https://www.hko.gov.hk/tc/gts/time/calendar/text/files/T{year}c.txt
// 这些文件是官方发布的农历对照表，是本引擎农历模块的权威门禁基准。
import { readFileSync, writeFileSync, readdirSync } from 'node:fs';

const inDir = process.argv[2] ?? '/tmp/hko';
const outPath = process.argv[3] ?? 'test/fixtures/hko-lunar.json';

const MONTH_NUM = {
  '正月': 1, '二月': 2, '三月': 3, '四月': 4, '五月': 5, '六月': 6,
  '七月': 7, '八月': 8, '九月': 9, '十月': 10, '十一月': 11, '十二月': 12,
};

// 繁体 -> 简体（仅节气名用到的字）
const TERM_MAP = {
  '驚蟄': '惊蛰', '穀雨': '谷雨', '小滿': '小满', '芒種': '芒种',
  '處暑': '处暑', '小寒': '小寒', '大寒': '大寒', '立春': '立春',
  '雨水': '雨水', '春分': '春分', '清明': '清明', '立夏': '立夏',
  '夏至': '夏至', '小暑': '小暑', '大暑': '大暑', '立秋': '立秋',
  '白露': '白露', '秋分': '秋分', '寒露': '寒露', '霜降': '霜降',
  '立冬': '立冬', '小雪': '小雪', '大雪': '大雪', '冬至': '冬至',
};

const DAY_NAMES = new Set([
  '初一','初二','初三','初四','初五','初六','初七','初八','初九','初十',
  '十一','十二','十三','十四','十五','十六','十七','十八','十九','二十',
  '廿一','廿二','廿三','廿四','廿五','廿六','廿七','廿八','廿九','三十',
]);

function pad(n, w = 2) { return String(n).padStart(w, '0'); }

const monthStarts = [];
const solarTerms = [];
const anomalies = [];
const years = [];
const coverage = [];

const files = readdirSync(inDir).filter((f) => /^T\d{4}c\.txt$/.test(f)).sort();
for (const f of files) {
  const year = Number(f.slice(1, 5));
  years.push(year);
  const text = readFileSync(inDir + '/' + f, 'utf8');
  let firstDate = null;
  let lastDate = null;
  let dayCount = 0;
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.replace(/^\uFEFF/, '').trim();
    if (!line) continue;
    const parts = line.split(/\s+/);
    const m = /^(\d{4})年(\d{1,2})月(\d{1,2})日$/.exec(parts[0] ?? '');
    if (!m) continue;
    const date = m[1] + '-' + pad(Number(m[2])) + '-' + pad(Number(m[3]));
    if (firstDate === null) firstDate = date;
    lastDate = date;
    dayCount++;
    const lunar = parts[1] ?? '';
    const term = parts[3] ?? '';

    if (term) {
      const name = TERM_MAP[term];
      if (name) solarTerms.push({ date, name });
      else anomalies.push({ file: f, date, kind: 'unknown-term', value: term });
    }

    if (lunar in MONTH_NUM) {
      monthStarts.push({ date, monthName: lunar, monthNumber: MONTH_NUM[lunar], isLeap: false });
    } else if (lunar.startsWith('閏') || lunar.startsWith('闰')) {
      const base = lunar.slice(1);
      const num = MONTH_NUM[base];
      if (num) monthStarts.push({ date, monthName: lunar, monthNumber: num, isLeap: true });
      else anomalies.push({ file: f, date, kind: 'unknown-leap-month', value: lunar });
    } else if (lunar === '初一') {
      anomalies.push({ file: f, date, kind: 'bare-chuyi', value: lunar });
    } else if (!DAY_NAMES.has(lunar)) {
      anomalies.push({ file: f, date, kind: 'unknown-lunar-field', value: lunar });
    }
  }
  // 记录该文件实际覆盖的日期范围：HKO 有个别年份文件残缺（如 1967 只有 46 行），
  // 门禁必须按实际覆盖范围比对，否则会把「源数据没有」误判成「引擎算错」。
  coverage.push({ year, firstDate, lastDate, dayCount });
}

monthStarts.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0));
solarTerms.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0));

// 月首日期去重检查（相邻文件交界处可能重复）
const dupDates = [];
for (let i = 1; i < monthStarts.length; i++) {
  if (monthStarts[i].date === monthStarts[i - 1].date) dupDates.push(monthStarts[i].date);
}

const out = {
  source: '香港天文台 公曆與農曆日期對照表',
  urlPattern: 'https://www.hko.gov.hk/tc/gts/time/calendar/text/files/T{year}c.txt',
  note: '官方发布的农历对照表；国标 GB/T 33661-2017 第 7.4 条规定历史段以紫金山天文台数据为准，故以官方发布表而非第三方库作为门禁基准。',
  years: [Math.min(...years), Math.max(...years)],
  fileCount: files.length,
  monthStartCount: monthStarts.length,
  solarTermCount: solarTerms.length,
  anomalies,
  coverage,
  incompleteFiles: coverage.filter((c) => c.dayCount < 365),
  duplicateMonthStartDates: dupDates,
  monthStarts,
  solarTerms,
};

writeFileSync(outPath, JSON.stringify(out, null, 1));
console.log('文件数 ' + files.length + '，年 ' + out.years[0] + '-' + out.years[1]);
console.log('月首 ' + monthStarts.length + ' 条，节气 ' + solarTerms.length + ' 条');
console.log('异常 ' + anomalies.length + ' 条，重复月首 ' + dupDates.length + ' 条');
const inc = coverage.filter((c) => c.dayCount < 365);
if (inc.length) {
  console.log('覆盖不完整的文件 ' + inc.length + ' 个:');
  for (const c of inc) console.log('  ' + c.year + ': ' + c.firstDate + ' ~ ' + c.lastDate + '（' + c.dayCount + ' 天）');
}
if (anomalies.length) console.log('异常样例: ' + JSON.stringify(anomalies.slice(0, 10)));
if (dupDates.length) console.log('重复样例: ' + JSON.stringify(dupDates.slice(0, 10)));
