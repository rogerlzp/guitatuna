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
import { deg, fmtBj, fromBjInput, toBjInput } from '../lib/format.ts';

export default function Almanac() {
  const [input, setInput] = useState(() => toBjInput(Date.now()));
  const [dayClock, setDayClock] = useState<DayBoundaryClock>('utc+8');
  const [termClock, setTermClock] = useState<string>('');
  const [zhongqiRule, setZhongqiRule] = useState<ZhongqiRule>('beijing-day');
  const [orderSystem, setOrderSystem] = useState<HouOrderSystem>('common');
  const [division, setDivision] = useState<HouDivision>('solar-longitude');
  const [includeVariants, setIncludeVariants] = useState(true);
  const [frame, setFrame] = useState<MansionFrame>('true');
  const [circle, setCircle] = useState<MansionCircle>('modern-360');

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

  return (
    <section>
      <h2>每日一节气</h2>

      <div className="grid">
        <label>
          时刻（按北京时间输入）
          <input type="datetime-local" value={input} onChange={(e) => setInput(e.target.value)} />
        </label>
        <label>
          月首日界时钟
          <select value={dayClock} onChange={(e) => setDayClock(e.target.value as DayBoundaryClock)}>
            <option value="utc+8">utc+8（默认）</option>
            <option value="beijing-lmt">beijing-lmt（北京地方平太阳时）</option>
            <option value="historical">historical（按切换年）</option>
          </select>
        </label>
        <label>
          节气日期日界时钟
          <select value={termClock} onChange={(e) => setTermClock(e.target.value)}>
            <option value="">沿用月首口径</option>
            <option value="utc+8">utc+8</option>
            <option value="beijing-lmt">beijing-lmt</option>
          </select>
        </label>
        <label>
          中气归属
          <select value={zhongqiRule} onChange={(e) => setZhongqiRule(e.target.value as ZhongqiRule)}>
            <option value="beijing-day">beijing-day（默认）</option>
            <option value="instant">instant（按时刻）</option>
          </select>
        </label>
        <label>
          候归属
          <select value={orderSystem} onChange={(e) => setOrderSystem(e.target.value as HouOrderSystem)}>
            <option value="common">common（通行整理本）</option>
            <option value="shixunjie-received">shixunjie-received（今本《时训解》）</option>
          </select>
        </label>
        <label>
          候划分
          <select value={division} onChange={(e) => setDivision(e.target.value as HouDivision)}>
            <option value="solar-longitude">solar-longitude（默认）</option>
            <option value="equal-duration">equal-duration</option>
            <option value="five-days">five-days</option>
          </select>
        </label>
        <label>
          宿参考系
          <select value={frame} onChange={(e) => setFrame(e.target.value as MansionFrame)}>
            <option value="true">true（真赤道）</option>
            <option value="mean">mean（平赤道）</option>
          </select>
        </label>
        <label>
          宿分圆
          <select value={circle} onChange={(e) => setCircle(e.target.value as MansionCircle)}>
            <option value="modern-360">modern-360</option>
            <option value="ancient-365.25">ancient-365.25</option>
          </select>
        </label>
        <label className="inline">
          <input type="checkbox" checked={includeVariants} onChange={(e) => setIncludeVariants(e.target.checked)} />
          输出节日各变体
        </label>
      </div>

      {error ? <p className="error">无法计算：{error}</p> : null}

      {almanac !== null ? (
        <>
          <table className="kv">
            <tbody>
              <tr><th>北京时间日期</th><td>{almanac.beijingDate.year}-{almanac.beijingDate.month}-{almanac.beijingDate.day}（日序 {almanac.dayNumber}）</td></tr>
              <tr>
                <th>农历</th>
                <td>
                  {almanac.lunar.lunarYear} 年{almanac.lunar.isLeapMonth ? '闰' : ''}{almanac.lunar.monthNumber} 月{almanac.lunar.lunarDay} 日
                  （该月 {almanac.lunar.monthDayCount} 天）
                </td>
              </tr>
              <tr>
                <th>当前节气</th>
                <td>{almanac.hou.solarTerm}（视黄经 {deg(almanac.hou.solarLongitudeDeg)}°）</td>
              </tr>
              <tr>
                <th>所属候</th>
                <td>
                  第 {almanac.hou.houIndex} 候 · {almanac.hou.hou.name}
                  {almanac.hou.hou.variants.length > 0
                    ? '（异文：' + almanac.hou.hou.variants.map((v) => v.name).join('、') + '）'
                    : ''}
                </td>
              </tr>
              <tr>
                <th>本候区间</th>
                <td>{fmtBj(almanac.hou.houStartUtcMs)} ~ {fmtBj(almanac.hou.houEndUtcMs)}</td>
              </tr>
              <tr>
                <th>前后「节」</th>
                <td>
                  {almanac.jieBracket.prev.name} {fmtBj(almanac.jieBracket.prev.utcMs)} → {almanac.jieBracket.next.name} {fmtBj(almanac.jieBracket.next.utcMs)}
                </td>
              </tr>
              <tr>
                <th>月相</th>
                <td>
                  {almanac.moonPhase.phaseName}（照亮 {deg(almanac.moonPhase.illuminatedFraction * 100, 1)}%，
                  日月黄经差 {deg(almanac.moonPhase.elongationDeg)}°）
                </td>
              </tr>
              <tr>
                <th>太阳所在宿</th>
                <td>
                  {almanac.sunMansion.mansion.name}（入宿 {deg(almanac.sunMansion.offsetDeg)}° / 宿度 {deg(almanac.sunMansion.extentDeg)}°）
                  {almanac.sunMansion.ambiguous && almanac.sunMansion.alternative !== null
                    ? '，距宿界仅 ' + deg(almanac.sunMansion.nearestBoundaryArcsec, 1) + '″，也可能属 ' + almanac.sunMansion.alternative.name
                    : ''}
                </td>
              </tr>
            </tbody>
          </table>

          <h3>当天节日</h3>
          {almanac.festivals.length === 0 ? (
            <p className="note">当天没有传统节日。</p>
          ) : (
            <ul className="list">
              {almanac.festivals.map((f, i) => (
                <li key={f.name + '-' + (f.variantId ?? 'main') + '-' + i}>
                  {f.name}{f.variantId !== null ? '（变体 ' + f.variantId + '）' : ''}
                  {f.label !== null ? ' · ' + f.label : ''}
                  {f.date !== null ? ' · ' + f.date.year + '-' + f.date.month + '-' + f.date.day : ' · 日期未解析'}
                  <span className="dim"> · 规则 {f.ruleType} · 来源 {f.sources.join('、')}</span>
                </li>
              ))}
            </ul>
          )}

          <h3>本次生效口径</h3>
          <table className="kv">
            <tbody>
              <tr>
                <th>月首日界时钟</th>
                <td>
                  所选 {almanac.conventions.lunar.dayBoundaryClock}
                  {almanac.conventions.lunar.lmtUntilYear !== null ? '（切换年 ' + almanac.conventions.lunar.lmtUntilYear + '）' : ''}
                  ；本月实际生效 {almanac.conventions.lunar.resolvedMonthDayBoundaryClock}
                </td>
              </tr>
              <tr>
                <th>节气日期日界时钟</th>
                <td>
                  所选 {almanac.conventions.lunar.termDayBoundaryClock ?? '沿用月首'}；本月实际生效 {almanac.conventions.lunar.resolvedTermDayBoundaryClock}
                </td>
              </tr>
              <tr><th>中气归属</th><td>{almanac.conventions.lunar.zhongqiRule}</td></tr>
              <tr><th>朔日歧义阈值</th><td>{almanac.conventions.lunar.ambiguitySeconds} 秒</td></tr>
              <tr><th>候归属 / 划分</th><td>{almanac.conventions.hou.orderSystem} / {almanac.conventions.hou.division}</td></tr>
              <tr><th>节日变体</th><td>{almanac.conventions.festival.includeVariants ? '输出' : '不输出'}</td></tr>
              <tr><th>宿参考系 / 分圆</th><td>{almanac.conventions.mansion.frame} / {almanac.conventions.mansion.circle}</td></tr>
              <tr>
                <th>ΔT</th>
                <td>
                  {deg(almanac.conventions.deltaT.seconds, 3)} 秒，来源 {almanac.conventions.deltaT.source}，
                  {almanac.conventions.deltaT.reliable ? '可靠' : '不可靠'}，
                  不确定性 {almanac.conventions.deltaT.uncertaintySeconds === null ? '无依据上界' : almanac.conventions.deltaT.uncertaintySeconds + ' 秒'}
                </td>
              </tr>
            </tbody>
          </table>

          {almanac.notes.length > 0 ? (
            <>
              <h3>需要留意</h3>
              <ul className="list">
                {almanac.notes.map((n, i) => (<li key={i}>{n}</li>))}
              </ul>
            </>
          ) : null}

          <details>
            <summary>结构化结果（JSON）</summary>
            <pre className="json">{JSON.stringify(almanac, null, 2)}</pre>
          </details>
        </>
      ) : null}
    </section>
  );
}
