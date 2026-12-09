import { useState } from 'react';
import {
  qimenFromSolar,
  exportQimen,
  canonicalJson,
  validateExport,
  DIRECTIONS,
  type JuMethod,
  type LateZiSchool,
  type QimenResult,
} from '@luopan/core';
import { deg, fmtBj, fromBjInput, toBjInput } from '../lib/format.ts';
import { exportJsonSmart } from '../lib/nativeBridge.ts';

interface QimenProps {
  readonly onToast: (msg: string) => void;
}

export default function Qimen({ onToast }: QimenProps) {
  const [input, setInput] = useState(() => toBjInput(Date.now()));
  const [juMethod, setJuMethod] = useState<JuMethod>('chaibu');
  const [lateZiSchool, setLateZiSchool] = useState<LateZiSchool>('next-day');
  const [showPro, setShowPro] = useState(false);

  const utcMs = fromBjInput(input);
  let result: QimenResult | null = null;
  let error = '';
  if (Number.isFinite(utcMs)) {
    try {
      result = qimenFromSolar(utcMs, { juMethod, lateZiSchool });
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  } else {
    error = '时刻格式不对';
  }

  async function doExport() {
    if (result === null) return;
    const env = exportQimen(
      result,
      { containsPersonalData: false, fields: { utcMs, juMethod, lateZiSchool } },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      onToast('导出校验失败：' + v.errors.join('；'));
      return;
    }
    const mode = await exportJsonSmart('luopan-qimen-' + utcMs + '.json', canonicalJson(env));
    onToast(mode === 'native' ? '已导出奇门排局 JSON' : '已下载奇门排局 JSON');
  }

  const chart = result?.chart ?? null;

  return (
    <>
      <div className="card" style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
        <span className="badge badge-ok">只做排局 · 定局与五层盘</span>
        <span className="note-text">不含格局吉凶、旺相休囚、门迫宫迫</span>
      </div>

      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">问事时刻与口径</h3>
          <button type="button" className="btn btn-sm btn-subtle" onClick={() => setInput(toBjInput(Date.now()))}>
            取当前时间
          </button>
        </div>
        <div className="form-grid">
          <label className="field">
            时刻（北京时间）
            <input type="datetime-local" value={input} onChange={(e) => setInput(e.target.value)} />
          </label>
          <label className="field">
            定局法
            <select value={juMethod} onChange={(e) => setJuMethod(e.target.value as JuMethod)}>
              <option value="chaibu">拆补法（默认，以节气交接时刻分元）</option>
              <option value="futou">符头法（超神接气置闰）</option>
            </select>
          </label>
          <label className="field">
            夜子时口径
            <select value={lateZiSchool} onChange={(e) => setLateZiSchool(e.target.value as LateZiSchool)}>
              <option value="next-day">23:00-24:00 日柱归次日（默认）</option>
              <option value="same-day">23:00-24:00 日柱归当日</option>
            </select>
          </label>
        </div>
      </div>

      {error ? <div className="error-box">无法排局：{error}</div> : null}

      {result !== null && chart !== null ? (
        <>
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">定局</h3>
              <span className="badge badge-gold">
                {chart.yinYang}遁 {chart.gameNumber} 局
              </span>
            </div>
            <table className="kv-table">
              <tbody>
                <tr>
                  <th>四柱</th>
                  <td className="tabular font-serif">
                    {result.pillars.year} {result.pillars.month} {result.pillars.day} {result.pillars.hour}
                  </td>
                </tr>
                <tr>
                  <th>节气 · 三元</th>
                  <td className="tabular">
                    {result.ju.jieQi} · {result.ju.yuanName}
                  </td>
                </tr>
                <tr>
                  <th>旬首 · 符首</th>
                  <td className="tabular font-serif">
                    {chart.xunHead} · {chart.fuShou}（飞布步数 {chart.flyStep}）
                  </td>
                </tr>
                <tr>
                  <th>值符（九星）</th>
                  <td>
                    {chart.zhiFuStar} · 落{chart.zhiFuPosition}宫
                    {chart.zhiFuInCenter ? '（寄坤二）' : ''}
                  </td>
                </tr>
                <tr>
                  <th>值使（八门）</th>
                  <td>
                    {chart.zhiShiDoor} · 落{chart.zhiShiPosition}宫
                    {chart.zhiShiInCenter ? '（寄坤二）' : ''}
                  </td>
                </tr>
                <tr>
                  <th>天禽寄宫</th>
                  <td>
                    {chart.tianQinPosition}宫 {chart.tianQinDirection}
                  </td>
                </tr>
                {result.ju.method === 'futou' ? (
                  <tr>
                    <th>符头 · 超接</th>
                    <td className="tabular">
                      {result.ju.fuTou ?? '—'}（上元符头 {result.ju.shangYuanFuTou ?? '—'}）·
                      {result.ju.chaoJie ?? '—'}
                      {result.ju.chaoJieDays !== null ? ' ' + result.ju.chaoJieDays + ' 日' : ''}
                      {result.ju.leap ? ' · 闰局' : ''}
                    </td>
                  </tr>
                ) : null}
                <tr>
                  <th>墙钟时间</th>
                  <td className="tabular">
                    {fmtBj(result.utcMs)}（UTC+8，未做夏令时校正）
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">九宫盘面</h3>
              <span className="section-label font-serif">洛书 · 后天八卦</span>
            </div>
            <div className="gong-grid">
              {chart.luoShu.map((gong, i) => {
                const isCenter = i === 4;
                const isZF = chart.luoShu[i] === chart.zhiFuPosition;
                const isZS = chart.luoShu[i] === chart.zhiShiPosition;
                const cls =
                  'gong-cell' +
                  (isCenter ? ' is-center' : '') +
                  (isZF ? ' zf' : '') +
                  (isZS ? ' zs' : '');
                return (
                  <div key={gong + i} className={cls}>
                    <div className="gong-head">
                      <span className="gong-name font-serif">{gong}</span>
                      <span className="gong-dir">{DIRECTIONS[i]}</span>
                    </div>
                    <div className="gong-god">{chart.eightGods[i] || (isCenter ? '' : '—')}</div>
                    <div className="gong-star font-serif">
                      {chart.nineStars[i]}
                      {isZF ? ' 符' : ''}
                    </div>
                    <div className="gong-gans">
                      <span className="gong-gan">
                        <span className="lbl">天</span>
                        <span className="ch">{chart.tianPan[i]}</span>
                      </span>
                      <span className="gong-gan">
                        <span className="lbl">地</span>
                        <span className="ch">{chart.diPan[i]}</span>
                      </span>
                    </div>
                    <div className="gong-door">
                      {chart.tianMen[i] || (isCenter ? '中宫' : '—')}
                      {isZS ? ' 使' : ''}
                    </div>
                  </div>
                );
              })}
            </div>
            <div className="gong-legend" style={{ marginTop: 10 }}>
              <span>金框＝值符（九星）</span>
              <span>朱框＝值使（八门）</span>
              <span>上为八神 · 中为九星 · 天/地为天盘/地盘干</span>
            </div>
          </div>

          <div className="card">
            <h3 className="card-title" style={{ marginBottom: 8 }}>
              四柱旬空与孤虚
            </h3>
            <table className="kv-table">
              <tbody>
                <tr>
                  <th>年柱</th>
                  <td>{voidText(result, 'year')}</td>
                </tr>
                <tr>
                  <th>月柱</th>
                  <td>{voidText(result, 'month')}</td>
                </tr>
                <tr>
                  <th>日柱</th>
                  <td>{voidText(result, 'day')}</td>
                </tr>
                <tr>
                  <th>时柱</th>
                  <td>{voidText(result, 'hour')}</td>
                </tr>
              </tbody>
            </table>
          </div>

          {result.notes.length > 0 ? (
            <div className="warn-box">
              <strong>需要留意：</strong>
              <ul style={{ margin: '4px 0 0', paddingLeft: 18 }}>
                {result.notes.map((n, i) => (
                  <li key={i}>{n}</li>
                ))}
              </ul>
            </div>
          ) : null}

          <div className="card">
            <button type="button" className="btn btn-primary" style={{ width: '100%' }} onClick={doExport}>
              📤 导出奇门排局 JSON
            </button>
          </div>

          <div className="accordion">
            <button type="button" className="accordion-trigger" onClick={() => setShowPro((v) => !v)}>
              <span>⚙ 口径明细与 ΔT 核验</span>
              <span>{showPro ? '收起 ▴' : '展开 ▾'}</span>
            </button>
            {showPro ? (
              <div className="accordion-body">
                <table className="kv-table">
                  <tbody>
                    {Object.entries(result.conventions).map(([k, v]) => (
                      <tr key={k}>
                        <th>{k}</th>
                        <td>{String(v)}</td>
                      </tr>
                    ))}
                    <tr>
                      <th>ΔT</th>
                      <td className="tabular">
                        {deg(result.deltaT.seconds, 3)} 秒 · {result.deltaT.source} ·{' '}
                        {result.deltaT.reliable ? '可靠' : '不可靠'}
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
            ) : null}
          </div>
        </>
      ) : null}
    </>
  );
}

function voidText(result: QimenResult, key: 'year' | 'month' | 'day' | 'hour'): string {
  const v = result.chart.voids[key];
  const parts: string[] = [];
  if (v.xunKong) parts.push(`旬空（孤）${v.xunKong['孤'].join('、')}`);
  if (v.guXu) parts.push(`孤 ${v.guXu['孤']}／虚 ${v.guXu['虚']}`);
  return parts.length > 0 ? parts.join('；') : '—';
}
