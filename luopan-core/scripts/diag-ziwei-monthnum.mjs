// 临时诊断：对比 buildLunarMonths 在不同区间的月份编号，定位 2015-12 月号漂移。
import { buildLunarMonths } from '../src/cal/lunar.ts';

function show(from, to) {
  const ms = buildLunarMonths(from, to, {});
  console.log(`\n=== buildLunarMonths(${from}, ${to}) 共 ${ms.length} 月 ===`);
  for (const m of ms) {
    const s = m.startDate;
    if (s.year >= 2015 && s.year <= 2016 && (s.month >= 10 || s.month <= 2)) {
      console.log(
        `${s.year}-${String(s.month).padStart(2, '0')}-${String(s.day).padStart(2, '0')}  ` +
        `年=${m.lunarYear} 月=${m.monthNumber}${m.isLeap ? '闰' : ' '} 天=${m.dayCount} 中气=${m.containsZhongqi ? '有' : '无'}`,
      );
    }
  }
}

show(2014, 2016);
show(2015, 2017);
