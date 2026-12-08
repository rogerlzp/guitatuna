import { useState } from 'react';
import {
  bazi,
  exportBazi,
  canonicalJson,
  validateExport,
  type TimeBase,
  type YearBoundary,
  type DayBoundary,
  type LateZiStem,
  type DayBoundaryClock,
  type Pillar,
  type BaziResult,
} from '@luopan/core';
import { deg, downloadJson, fmtBj, fromBjInput, pad, toBjInput } from '../lib/format.ts';
import { clearBirth, loadBirth, saveBirth } from '../lib/birthStore.ts';

function fmtWallClock(w: { year: number; month: number; day: number; hour: number; minute: number }): string {
  return w.year + '-' + pad(w.month) + '-' + pad(w.day) + ' ' + pad(w.hour) + ':' + pad(w.minute);
}

function PillarRow({ label, p }: { label: string; p: Pillar }) {
  return (
    <tr>
      <th>{label}</th>
      <td>
        <strong>{p.stem}{p.branch}</strong>
        <span className="dim"> · 藏干 {p.hiddenStems.join('、')}</span>
        {p.ambiguous ? (
          <span className="warn">
            {' '}· 距边界 {p.boundaryGapSeconds === null ? '—' : deg(p.boundaryGapSeconds, 1) + ' 秒'}，
            也可能是 {p.alternative === null ? '—' : p.alternative.stem + p.alternative.branch}
          </span>
        ) : null}
      </td>
    </tr>
  );
}

export default function Bazi() {
  const saved = loadBirth();
  const [input, setInput] = useState(() => (saved !== null ? toBjInput(saved.utcMs) : toBjInput(Date.now())));
  const [longitude, setLongitude] = useState(saved !== null ? saved.longitude : 121.47);
  const [label, setLabel] = useState(saved !== null ? saved.label : '');
  const [timeBase, setTimeBase] = useState<TimeBase>('true-solar');
  const [yearBoundary, setYearBoundary] = useState<YearBoundary>('lichun');
  const [dayBoundary, setDayBoundary] = useState<DayBoundary>('midnight');
  const [lateZiStem, setLateZiStem] = useState<LateZiStem>('next-day');
  const [dayClock, setDayClock] = useState<DayBoundaryClock>('utc+8');
  const [note, setNote] = useState('');

  const utcMs = fromBjInput(input);
  let result: BaziResult | null = null;
  let error = '';
  if (Number.isFinite(utcMs) && Number.isFinite(longitude)) {
    try {
      result = bazi(utcMs, longitude, { timeBase, yearBoundary, dayBoundary, lateZiStem, dayBoundaryClock: dayClock });
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  } else {
    error = '生辰或经度格式不对';
  }

  function doExport() {
    if (result === null) return;
    const env = exportBazi(
      result,
      { containsPersonalData: true, fields: { birthUtcMs: utcMs, birthLongitude: longitude, birthPlaceLabel: label } },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      setNote('导出校验失败：' + v.errors.join('；'));
      return;
    }
    downloadJson('luopan-bazi-' + utcMs + '.json', canonicalJson(env));
    setNote('已导出（信封标记 containsPersonalData=true，请自行保管）。');
  }

  function doSave() {
    if (!Number.isFinite(utcMs)) {
      setNote('生辰格式不对，未保存。');
      return;
    }
    saveBirth({ utcMs, longitude, label });
    setNote('已保存到本机浏览器（localStorage）。');
  }

  function doClear() {
    clearBirth();
    setNote('已删除本机保存的生辰。');
  }

  return (
    <section>
      <h2>八字排盘</h2>
      <p className="note">
        只做干支与历法计算，不含吉凶断言、预测或改运建议。生辰只留在本机浏览器，可导出、可删除；本工具不做任何埋点。
      </p>

      <div className="grid">
        <label>
          出生时刻（按北京时间输入）
          <input type="datetime-local" value={input} onChange={(e) => setInput(e.target.value)} />
        </label>
        <label>
          出生地经度（东经为正）
          <input type="number" step="0.0001" value={longitude} onChange={(e) => setLongitude(Number(e.target.value))} />
        </label>
        <label>
          备注（仅本机保存）
          <input type="text" value={label} onChange={(e) => setLabel(e.target.value)} placeholder="可不填" />
        </label>
        <label>
          时间基准
          <select value={timeBase} onChange={(e) => setTimeBase(e.target.value as TimeBase)}>
            <option value="true-solar">true-solar（真太阳时，默认）</option>
            <option value="mean-solar">mean-solar（平太阳时）</option>
            <option value="beijing">beijing（北京时间）</option>
          </select>
        </label>
        <label>
          年界
          <select value={yearBoundary} onChange={(e) => setYearBoundary(e.target.value as YearBoundary)}>
            <option value="lichun">lichun（立春换年，默认）</option>
            <option value="chunjie">chunjie（春节换年）</option>
          </select>
        </label>
        <label>
          日界
          <select value={dayBoundary} onChange={(e) => setDayBoundary(e.target.value as DayBoundary)}>
            <option value="midnight">midnight（子时换日于午夜，默认）</option>
            <option value="zi-hour">zi-hour（23:00 换日）</option>
          </select>
        </label>
        <label>
          晚子时天干
          <select value={lateZiStem} onChange={(e) => setLateZiStem(e.target.value as LateZiStem)}>
            <option value="next-day">next-day（按次日，默认）</option>
            <option value="same-day">same-day（按当日）</option>
          </select>
        </label>
        <label>
          农历日界时钟
          <select value={dayClock} onChange={(e) => setDayClock(e.target.value as DayBoundaryClock)}>
            <option value="utc+8">utc+8（默认）</option>
            <option value="beijing-lmt">beijing-lmt</option>
            <option value="historical">historical</option>
          </select>
        </label>
      </div>

      <div className="row wrap">
        <button type="button" onClick={doSave}>保存生辰到本机</button>
        <button type="button" onClick={doClear}>删除本机生辰</button>
        <button type="button" onClick={doExport} disabled={result === null}>导出结构化 JSON</button>
      </div>
      {note ? <p className="note">{note}</p> : null}

      {error ? <p className="error">无法排盘：{error}</p> : null}

      {result !== null ? (
        <>
          <h3>四柱</h3>
          <table className="kv">
            <tbody>
              <PillarRow label="年柱" p={result.year} />
              <PillarRow label="月柱" p={result.month} />
              <PillarRow label="日柱" p={result.day} />
              <PillarRow label="时柱" p={result.hour} />
            </tbody>
          </table>

          <h3>排盘时间</h3>
          <table className="kv">
            <tbody>
              <tr>
                <th>所用墙钟时间</th>
                <td>
                  {fmtWallClock(result.time.wallClock)}（口径 {result.time.timeBase}）
                </td>
              </tr>
              <tr><th>经度修正</th><td>{deg(result.time.longitudeCorrectionMinutes, 2)} 分钟</td></tr>
              <tr><th>均时差</th><td>{deg(result.time.equationOfTimeMinutes, 2)} 分钟</td></tr>
              <tr><th>总修正</th><td>{deg(result.time.totalCorrectionMinutes, 2)} 分钟</td></tr>
              <tr>
                <th>农历</th>
                <td>
                  {result.lunar.lunarYear} 年{result.lunar.isLeapMonth ? '闰' : ''}{result.lunar.monthNumber} 月{result.lunar.lunarDay} 日
                </td>
              </tr>
              <tr>
                <th>ΔT</th>
                <td>
                  {deg(result.deltaT.seconds, 3)} 秒，来源 {result.deltaT.source}，
                  {result.deltaT.reliable ? '可靠' : '不可靠'}，
                  不确定性 {result.deltaT.uncertaintySeconds === null ? '无依据上界' : result.deltaT.uncertaintySeconds + ' 秒'}
                </td>
              </tr>
            </tbody>
          </table>

          <h3>柱边界</h3>
          <ul className="list">
            {result.boundaries.map((b, i) => (
              <li key={i}>
                {b.name}（{b.kind}）：{b.utcMs === null ? '墙钟口径 ' + fmtBj(b.wallMs) : fmtBj(b.utcMs, true)}
              </li>
            ))}
          </ul>

          <h3>本次生效口径</h3>
          <table className="kv">
            <tbody>
              <tr><th>时间基准</th><td>{result.conventions.timeBase}</td></tr>
              <tr><th>年界 / 日界</th><td>{result.conventions.yearBoundary} / {result.conventions.dayBoundary}</td></tr>
              <tr><th>晚子时天干</th><td>{result.conventions.lateZiStem}</td></tr>
              <tr><th>中气归属</th><td>{result.conventions.zhongqiRule}</td></tr>
              <tr>
                <th>农历日界时钟</th>
                <td>
                  {result.conventions.dayBoundaryClock}
                  {result.conventions.lmtUntilYear !== null ? '（切换年 ' + result.conventions.lmtUntilYear + '）' : ''}
                </td>
              </tr>
              <tr><th>歧义阈值</th><td>{result.conventions.ambiguitySeconds} 秒</td></tr>
              <tr><th>藏干顺序</th><td>{result.conventions.hiddenStemOrder}</td></tr>
              <tr><th>日干支公式</th><td>{result.conventions.dayGanzhiFormula}</td></tr>
              <tr><th>年干支锚点</th><td>{result.conventions.yearGanzhiAnchor}</td></tr>
            </tbody>
          </table>

          {result.notes.length > 0 ? (
            <>
              <h3>需要留意</h3>
              <ul className="list">
                {result.notes.map((n, i) => (<li key={i}>{n}</li>))}
              </ul>
            </>
          ) : null}
        </>
      ) : null}
    </section>
  );
}
