import { useState } from 'react';
import {
  dailyAlmanac,
  type DayBoundaryClock,
  type ZhongqiRule,
  type HouOrderSystem,
  type HouDivision,
  type MansionFrame,
  type MansionCircle,
} from '@luopan/core';
import MoonPhaseSvg from '../components/MoonPhaseSvg.tsx';
import { deg, fmtBj, fromBjInput, toBjInput } from '../lib/format.ts';
import { copyTextSmart } from '../lib/nativeBridge.ts';

interface AlmanacProps {
  readonly onToast: (msg: string) => void;
}

const DAY_MS = 86400000;

export default function Almanac({ onToast }: AlmanacProps) {
  const [input, setInput] = useState(() => toBjInput(Date.now()));
  const [dayClock, setDayClock] = useState<DayBoundaryClock>('utc+8');
  const [termClock, setTermClock] = useState<string>('');
  const [zhongqiRule, setZhongqiRule] = useState<ZhongqiRule>('beijing-day');
  const [orderSystem, setOrderSystem] = useState<HouOrderSystem>('common');
  const [division, setDivision] = useState<HouDivision>('solar-longitude');
  const [includeVariants, setIncludeVariants] = useState(true);
  const [frame, setFrame] = useState<MansionFrame>('true');
  const [circle, setCircle] = useState<MansionCircle>('modern-360');
  const [showConventions, setShowConventions] = useState(false);

  const utcMs = fromBjInput(input);
  let almanac = null;
  let error = '';
  if (Number.isFinite(utcMs)) {
    try {
      const lunar: {
        dayBoundaryClock?: DayBoundaryClock;
        termDayBoundaryClock?: DayBoundaryClock;
        zhongqiRule?: ZhongqiRule;
      } = { dayBoundaryClock: dayClock, zhongqiRule };
      if (termClock !== '') lunar.termDayBoundaryClock = termClock as DayBoundaryClock;
      almanac = dailyAlmanac(utcMs, {
        lunar,
        hou: { orderSystem, division },
        festival: { includeVariants },
        mansion: { frame, circle },
      });
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  } else {
    error = '时刻格式不对';
  }

  function shiftDay(days: number) {
    const base = Number.isFinite(utcMs) ? utcMs : Date.now();
    setInput(toBjInput(base + days * DAY_MS));
  }

  const houSpan =
    almanac !== null
      ? Math.max(1, almanac.hou.houEndUtcMs - almanac.hou.houStartUtcMs)
      : 1;
  const houProgress =
    almanac !== null
      ? Math.max(0, Math.min(100, ((utcMs - almanac.hou.houStartUtcMs) / houSpan) * 100))
      : 0;

  return (
    <>
      {/* 顶部日期快切与口径摘要条 */}
      <div className="card" style={{ padding: '10px 12px' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6, flexWrap: 'wrap' }}>
          <div className="pill-row" style={{ gap: 6 }}>
            <button type="button" className="btn btn-sm btn-subtle" onClick={() => shiftDay(-1)}>
              ◀ 前一日
            </button>
            <button
              type="button"
              className="btn btn-sm btn-subtle"
              onClick={() => setInput(toBjInput(Date.now()))}
            >
              回到此刻
            </button>
            <button type="button" className="btn btn-sm btn-subtle" onClick={() => shiftDay(1)}>
              后一日 ▶
            </button>
          </div>
          <button
            type="button"
            className="badge badge-gold"
            style={{ border: 'none', cursor: 'pointer' }}
            onClick={() => setShowConventions((v) => !v)}
          >
            口径：{dayClock} · {frame === 'true' ? '真赤道' : '平赤道'} ▾
          </button>
        </div>

        <label className="field" style={{ marginTop: 10 }}>
          查询时刻（北京时间）
          <input type="datetime-local" value={input} onChange={(e) => setInput(e.target.value)} />
        </label>
      </div>

      {error ? <div className="error-box">无法计算：{error}</div> : null}

      {almanac !== null ? (
        <>
          {/* 东方历法主卡：节气 · 七十二候 · 农历 · 月相 */}
          <div className="card">
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 14 }}>
              <div style={{ flex: 1, minWidth: 0 }}>
                <div className="section-label tabular">
                  公历 {almanac.beijingDate.year}-{almanac.beijingDate.month}-{almanac.beijingDate.day}
                </div>
                <div
                  className="font-serif"
                  style={{ fontSize: '2rem', fontWeight: 700, color: 'var(--vermilion)', lineHeight: 1.15, marginTop: 2 }}
                >
                  {almanac.hou.solarTerm}
                </div>
                <div style={{ fontSize: '0.96rem', fontWeight: 600, marginTop: 4 }}>
                  <span className="font-serif">
                    {almanac.lunar.lunarYear}年{almanac.lunar.isLeapMonth ? '闰' : ''}
                    {almanac.lunar.monthNumber}月{almanac.lunar.lunarDay}日
                  </span>
                  <span className="note-text" style={{ marginLeft: 6 }}>
                    （{almanac.lunar.monthDayCount}天）
                  </span>
                </div>
                <div style={{ marginTop: 8 }}>
                  <span className="badge badge-gold">
                    第 {almanac.hou.houIndex} 候 · {almanac.hou.hou.name}
                  </span>
                </div>
              </div>

              <div style={{ textAlign: 'center', flexShrink: 0 }}>
                <MoonPhaseSvg
                  illuminatedFraction={almanac.moonPhase.illuminatedFraction}
                  elongationDeg={almanac.moonPhase.elongationDeg}
                />
                <div style={{ fontSize: '0.8rem', fontWeight: 600, marginTop: 2 }}>
                  {almanac.moonPhase.phaseName}
                </div>
                <div className="note-text tabular">
                  照亮 {deg(almanac.moonPhase.illuminatedFraction * 100, 1)}%
                </div>
              </div>
            </div>

            {almanac.hou.hou.variants.length > 0 ? (
              <p className="note-text" style={{ marginTop: 8 }}>
                物候异文：{almanac.hou.hou.variants.map((v) => v.name).join('、')}
              </p>
            ) : null}

            {/* 本候区间进度条 */}
            <div style={{ marginTop: 12, paddingTop: 10, borderTop: '1px solid var(--border)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.76rem', color: 'var(--ink-muted)' }}>
                <span>本候进程 · 视黄经 {deg(almanac.hou.solarLongitudeDeg, 2)}°</span>
                <span className="tabular">{houProgress.toFixed(0)}%</span>
              </div>
              <div className="wall-bar-track">
                <div className="wall-bar-fill" style={{ width: `${houProgress}%` }} />
              </div>
              <div className="note-text tabular">
                {fmtBj(almanac.hou.houStartUtcMs)} ~ {fmtBj(almanac.hou.houEndUtcMs)}
              </div>
            </div>
          </div>

          {/* 天文坐标与节气跨度 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">二十八宿与月令「节」界</h3>
              <span className="badge badge-ok">太阳所在宿</span>
            </div>

            <div className="sub-metrics">
              <div className="metric-box">
                <div className="label">太阳所在星宿</div>
                <div className="value font-serif" style={{ color: 'var(--vermilion)' }}>
                  {almanac.sunMansion.mansion.name}宿
                </div>
                <div className="sub tabular">
                  入宿 {deg(almanac.sunMansion.offsetDeg)}° / 宿度 {deg(almanac.sunMansion.extentDeg)}°
                </div>
              </div>
              <div className="metric-box">
                <div className="label">日月黄经差</div>
                <div className="value tabular" style={{ color: 'var(--gold)' }}>
                  {deg(almanac.moonPhase.elongationDeg, 1)}°
                </div>
                <div className="sub tabular">日序 {almanac.dayNumber}</div>
              </div>
            </div>

            {almanac.sunMansion.ambiguous && almanac.sunMansion.alternative !== null ? (
              <div className="warn-box" style={{ marginTop: 10 }}>
                太阳距宿界仅 {deg(almanac.sunMansion.nearestBoundaryArcsec, 1)}″，也可能属「
                {almanac.sunMansion.alternative.name}宿」。
              </div>
            ) : null}

            <div className="card-subtle" style={{ marginTop: 10 }}>
              <div className="section-label" style={{ marginBottom: 4 }}>
                前后「节」（八字月柱分界）
              </div>
              <div className="tabular" style={{ fontSize: '0.84rem' }}>
                <strong>{almanac.jieBracket.prev.name}</strong> {fmtBj(almanac.jieBracket.prev.utcMs)}
                <span style={{ margin: '0 6px', color: 'var(--ink-faint)' }}>→</span>
                <strong>{almanac.jieBracket.next.name}</strong> {fmtBj(almanac.jieBracket.next.utcMs)}
              </div>
            </div>
          </div>

          {/* 传统节日卡片 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">当天传统节日</h3>
              <span className="section-label">{almanac.festivals.length} 项</span>
            </div>
            {almanac.festivals.length === 0 ? (
              <p className="note-text">当天无传统节日记录。</p>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {almanac.festivals.map((f, i) => (
                  <div key={f.name + '-' + (f.variantId ?? 'main') + '-' + i} className="card-subtle">
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                      <strong className="font-serif" style={{ fontSize: '0.96rem' }}>
                        {f.name}
                        {f.variantId !== null ? `（变体 ${f.variantId}）` : ''}
                      </strong>
                      <span className="badge badge-gold">{f.ruleType}</span>
                    </div>
                    {f.label !== null ? <div className="note-text" style={{ marginTop: 3 }}>{f.label}</div> : null}
                    <div className="note-text" style={{ marginTop: 3 }}>
                      来源：{f.sources.join('、')}
                      {f.date !== null ? ` · ${f.date.year}-${f.date.month}-${f.date.day}` : ''}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          {almanac.notes.length > 0 ? (
            <div className="warn-box">
              <strong>口径与精度留意：</strong>
              <ul style={{ margin: '4px 0 0', paddingLeft: 18 }}>
                {almanac.notes.map((n, i) => (
                  <li key={i} style={{ margin: '2px 0' }}>{n}</li>
                ))}
              </ul>
            </div>
          ) : null}

          {/* 折叠专业口径与 JSON */}
          <div className="accordion">
            <button type="button" className="accordion-trigger" onClick={() => setShowConventions((v) => !v)}>
              <span>⚙ 历法口径切换、ΔT 核验与原始 JSON</span>
              <span>{showConventions ? '收起 ▴' : '展开 ▾'}</span>
            </button>

            {showConventions ? (
              <div className="accordion-body">
                <div className="form-grid">
                  <label className="field">
                    月首日界时钟
                    <select value={dayClock} onChange={(e) => setDayClock(e.target.value as DayBoundaryClock)}>
                      <option value="utc+8">utc+8（默认）</option>
                      <option value="beijing-lmt">beijing-lmt（北京平太阳时）</option>
                      <option value="historical">historical（按切换年）</option>
                    </select>
                  </label>
                  <label className="field">
                    节气日期日界时钟
                    <select value={termClock} onChange={(e) => setTermClock(e.target.value)}>
                      <option value="">沿用月首口径</option>
                      <option value="utc+8">utc+8</option>
                      <option value="beijing-lmt">beijing-lmt</option>
                    </select>
                  </label>
                  <label className="field">
                    中气归属
                    <select value={zhongqiRule} onChange={(e) => setZhongqiRule(e.target.value as ZhongqiRule)}>
                      <option value="beijing-day">beijing-day（默认）</option>
                      <option value="instant">instant（按时刻）</option>
                    </select>
                  </label>
                  <label className="field">
                    候归属
                    <select value={orderSystem} onChange={(e) => setOrderSystem(e.target.value as HouOrderSystem)}>
                      <option value="common">common（通行整理本）</option>
                      <option value="shixunjie-received">shixunjie-received（《时训解》）</option>
                    </select>
                  </label>
                  <label className="field">
                    候划分
                    <select value={division} onChange={(e) => setDivision(e.target.value as HouDivision)}>
                      <option value="solar-longitude">solar-longitude（默认）</option>
                      <option value="equal-duration">equal-duration</option>
                      <option value="five-days">five-days</option>
                    </select>
                  </label>
                  <label className="field">
                    宿参考系
                    <select value={frame} onChange={(e) => setFrame(e.target.value as MansionFrame)}>
                      <option value="true">true（真赤道）</option>
                      <option value="mean">mean（平赤道）</option>
                    </select>
                  </label>
                  <label className="field">
                    宿分圆
                    <select value={circle} onChange={(e) => setCircle(e.target.value as MansionCircle)}>
                      <option value="modern-360">modern-360</option>
                      <option value="ancient-365.25">ancient-365.25</option>
                    </select>
                  </label>
                </div>

                <label className="checkbox-row">
                  <input
                    type="checkbox"
                    checked={includeVariants}
                    onChange={(e) => setIncludeVariants(e.target.checked)}
                  />
                  <span>输出节日各文献变体</span>
                </label>

                <table className="kv-table">
                  <tbody>
                    <tr>
                      <th>本月生效月首时钟</th>
                      <td>
                        {almanac.conventions.lunar.resolvedMonthDayBoundaryClock}
                        {almanac.conventions.lunar.lmtUntilYear !== null
                          ? `（切换年 ${almanac.conventions.lunar.lmtUntilYear}）`
                          : ''}
                      </td>
                    </tr>
                    <tr>
                      <th>生效节气日界</th>
                      <td>{almanac.conventions.lunar.resolvedTermDayBoundaryClock}</td>
                    </tr>
                    <tr>
                      <th>朔日歧义阈值</th>
                      <td className="tabular">{almanac.conventions.lunar.ambiguitySeconds} 秒</td>
                    </tr>
                    <tr>
                      <th>ΔT（TT − UT1）</th>
                      <td className="tabular">
                        {deg(almanac.conventions.deltaT.seconds, 3)} 秒 · 来源 {almanac.conventions.deltaT.source} ·{' '}
                        {almanac.conventions.deltaT.reliable ? '可靠' : '不可靠'}
                      </td>
                    </tr>
                  </tbody>
                </table>

                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span className="section-label">结构化原始数据</span>
                  <button
                    type="button"
                    className="btn btn-sm btn-subtle"
                    onClick={async () => {
                      const ok = await copyTextSmart(JSON.stringify(almanac, null, 2));
                      onToast(ok ? '已复制历法 JSON 到剪贴板' : '复制失败');
                    }}
                  >
                    复制 JSON
                  </button>
                </div>
                <pre className="json-pre">{JSON.stringify(almanac, null, 2)}</pre>
              </div>
            ) : null}
          </div>
        </>
      ) : null}
    </>
  );
}
