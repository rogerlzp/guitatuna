// 汇总门禁入口：一次跑完所有门禁并给出汇总表。
//
// 「判定型」门禁有明确的通过/失败（失败时 process.exit(1)）；
// 「测量型」门禁只输出统计与差异，没有通过/失败判定，这里只报告退出码
// （退出码非 0 视为脚本本身出错，同样算失败）。
//
// 慢门禁（gate-jieqi 1900-2100、gate-bazi 2000-2030）默认跳过，加 --with-slow 才跑。
//
// 用法：node scripts/gate-all.mjs [--with-slow]
import { spawnSync } from 'node:child_process';

const withSlow = process.argv.includes('--with-slow');

const GATES = [
  { name: 'gate-engine', args: ['scripts/gate-engine.mjs'], kind: '判定' },
  { name: 'gate-compass', args: ['scripts/gate-compass.mjs'], kind: '判定' },
  { name: 'gate-fengshui', args: ['scripts/gate-fengshui.mjs'], kind: '判定' },
  { name: 'gate-export', args: ['scripts/gate-export.mjs'], kind: '判定' },
  { name: 'gate-culture', args: ['scripts/gate-culture.mjs'], kind: '判定' },
  { name: 'gate-ziwei', args: ['scripts/gate-ziwei.mjs'], kind: '判定' },
  { name: 'gate-liuyao', args: ['scripts/gate-liuyao.mjs'], kind: '判定' },
  { name: 'gate-luban', args: ['scripts/gate-luban.mjs'], kind: '判定' },
  { name: 'gate-qimen', args: ['scripts/gate-qimen.mjs'], kind: '判定' },
  { name: 'gate-mansions', args: ['scripts/gate-mansions.mjs'], kind: '判定' },
  { name: 'gate-lunar-hko', args: ['scripts/gate-lunar-hko.mjs', 'beijing-day'], kind: '判定' },
  { name: 'gate-lunar-hko-lmt', args: ['scripts/gate-lunar-hko.mjs', 'beijing-day', '--day-boundary', 'historical', '--lmt-until-year', '1929'], kind: '判定' },
  { name: 'gate-lunar-hko-best', args: ['scripts/gate-lunar-hko.mjs', 'beijing-day', '--day-boundary', 'historical', '--lmt-until-year', '1929', '--term-clock', 'utc+8'], kind: '判定' },
  { name: 'gate-terms-hko', args: ['scripts/gate-terms-hko.mjs', '--term-clock', 'utc+8'], kind: '判定' },
  { name: 'gate-lunar-dayboundary', args: ['scripts/gate-lunar-dayboundary.mjs', '--no-deltat'], kind: '测量' },
  { name: 'gate-moon-ganzhi', args: ['scripts/gate-moon-ganzhi.mjs'], kind: '测量' },
  { name: 'gate-sunrise', args: ['scripts/gate-sunrise.mjs'], kind: '测量' },
  { name: 'gate-jieqi', args: ['scripts/gate-jieqi.mjs', '1900', '2100'], kind: '测量', slow: true },
  { name: 'gate-bazi', args: ['scripts/gate-bazi.mjs', '2000', '2030', '3'], kind: '测量', slow: true },
];

const results = [];
for (const g of GATES) {
  if (g.slow === true && !withSlow) {
    results.push({ name: g.name, kind: g.kind, status: '跳过（加 --with-slow 才跑）', code: null, seconds: 0, tail: '' });
    continue;
  }
  const t0 = Date.now();
  const r = spawnSync(process.execPath, g.args, { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
  const seconds = (Date.now() - t0) / 1000;
  const out = (r.stdout || '') + (r.stderr || '');
  results.push({
    name: g.name,
    kind: g.kind,
    status: r.status === 0 ? '通过' : '失败',
    code: r.status,
    seconds,
    tail: r.status === 0 ? '' : out.split('\n').slice(-40).join('\n'),
  });
  console.log('[' + g.name + '] ' + (r.status === 0 ? '通过' : '失败（退出码 ' + r.status + '）') + '，' + seconds.toFixed(1) + ' 秒');
}

console.log('');
console.log('=== 汇总 ===');
for (const r of results) {
  console.log('  ' + r.name.padEnd(18) + r.kind + '  ' + r.status + (r.code === null ? '' : '（退出码 ' + r.code + '，' + r.seconds.toFixed(1) + ' 秒）'));
}
const failed = results.filter((r) => r.code !== null && r.code !== 0);
if (failed.length > 0) {
  console.log('');
  for (const f of failed) {
    console.log('--- ' + f.name + ' 输出末尾 ---');
    console.log(f.tail);
  }
}
console.log('');
console.log(failed.length === 0 ? '全部已执行的门禁通过' : '有 ' + failed.length + ' 个门禁失败');
if (failed.length > 0) process.exit(1);
