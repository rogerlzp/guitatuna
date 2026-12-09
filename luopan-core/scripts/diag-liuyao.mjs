import { castByCoins, castByNumbers, installLiuyao, liuyaoFromSolar } from '../src/liuyao/liuyao.ts';

function show(title, r) {
  console.log('== ' + title + ' ==');
  console.log('  本卦 ' + r.original.name + ' 动爻 ' + JSON.stringify(r.movingLines) + ' 变卦 ' + r.changed.name);
  console.log('  卦画 ' + r.lines.join('') + ' -> ' + r.changedLines.join(''));
}

show('数字起卦(1,1)', castByNumbers(1, 1));
show('数字起卦(1,5)', castByNumbers(1, 5));
show('摇卦全三背', castByCoins([3, 3, 3, 3, 3, 3]));
show('摇卦全零背', castByCoins([0, 0, 0, 0, 0, 0]));
show('摇卦(2,1,2,1,1,2)', castByCoins([2, 1, 2, 1, 1, 2]));

console.log('== 装卦 乾为天（日干甲）==');
const inst = installLiuyao([1, 1, 1, 1, 1, 1], { dayStemIndex: 0 });
console.log('  宫 ' + inst.palaceName + ' 世 ' + inst.worldLine + ' 应 ' + inst.respondLine);
for (const l of inst.lines) {
  console.log('   ' + l.position + ' ' + l.yinYang + ' ' + l.gan + l.zhi + ' ' + l.element + ' ' + l.relative +
    ' ' + (l.spirit ?? '-') + (l.isWorld ? ' 世' : '') + (l.isRespond ? ' 应' : '') +
    (l.hidden ? ' 伏:' + l.hidden.gan + l.hidden.zhi + l.hidden.relative : ''));
}

console.log('== 装卦 天风姤（日干甲）==');
const inst2 = installLiuyao(castByNumbers(1, 5).lines, { dayStemIndex: 0 });
console.log('  宫 ' + inst2.palaceName + ' 世 ' + inst2.worldLine + ' 应 ' + inst2.respondLine);
for (const l of inst2.lines) {
  console.log('   ' + l.position + ' ' + l.yinYang + ' ' + l.gan + l.zhi + ' ' + l.relative +
    (l.isWorld ? ' 世' : '') + (l.isRespond ? ' 应' : '') +
    (l.hidden ? ' 伏:' + l.hidden.gan + l.hidden.zhi + l.hidden.relative : ''));
}

console.log('== 时间起卦 2026-06-15 06:30 北京 ==');
const r = liuyaoFromSolar(Date.UTC(2026, 5, 15, 6, 30, 0) - 8 * 3600 * 1000);
console.log('  农历 ' + r.lunar.lunarYear + '.' + r.lunar.monthNumber + '.' + r.lunar.lunarDay +
  ' 日干支 ' + r.dayGanzhi.stem + r.dayGanzhi.branch + ' 时支序 ' + r.cast.inputs.hourBranchNumber);
console.log('  本卦 ' + r.cast.original.name + ' 动爻 ' + r.cast.movingLines + ' 变卦 ' + r.cast.changed.name);
console.log('  体 ' + r.meihua.bodyTrigram.name + ' 用 ' + r.meihua.useTrigram.name + ' 互 ' + r.meihua.mutual.name);
