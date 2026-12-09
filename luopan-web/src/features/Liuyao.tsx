import { useState } from 'react';
import {
  castByNumbers,
  castByCoins,
  liuyaoFromCast,
  liuyaoFromSolar,
  exportLiuyao,
  canonicalJson,
  validateExport,
  COIN_YAO_NAMES,
  type CastMethod,
  type HexagramInfo,
  type LiuyaoResult,
  type DeltaTResult,
  type LiuyaoFromSolarResult,
} from '@luopan/core';
import { fmtBj, fromBjInput, toBjInput } from '../lib/format.ts';
import { exportJsonSmart } from '../lib/nativeBridge.ts';

interface LiuyaoProps {
  readonly onToast: (msg: string) => void;
}

const POS_LABELS = ['初', '二', '三', '四', '五', '上'];

function LineBar({ yang, moving }: { yang: boolean; moving: boolean }) {
  return (
    <span className={'yao-draw' + (moving ? ' moving' : '')}>
      {yang ? (
        <span className="yao-solid" />
      ) : (
        <>
          <span className="yao-half" />
          <span className="yao-gap" />
          <span className="yao-half" />
        </>
      )}
    </span>
  );
}

function HexBlock({ info, movingSet, label }: { info: HexagramInfo; movingSet: Set<number>; label: string }) {
  const lines = info.lines;
  return (
    <div>
      <div className="section-label" style={{ marginBottom: 6 }}>
        {label} · <strong className="font-serif">{info.name}</strong>
      </div>
      <div className="hex-stack">
        {[6, 5, 4, 3, 2, 1].map((pos) => (
          <div className="hex-line-row" key={pos}>
            <span className="hex-line-label">{POS_LABELS[pos - 1]}</span>
            <LineBar yang={lines[pos - 1] === 1} moving={movingSet.has(pos)} />
          </div>
        ))}
      </div>
      <div className="note-text" style={{ marginTop: 6 }}>
        上卦 {info.upper.name}
        {info.upper.symbol} · 下卦 {info.lower.name}
        {info.lower.symbol}
      </div>
    </div>
  );
}

export default function Liuyao({ onToast }: LiuyaoProps) {
  const [method, setMethod] = useState<CastMethod>('time');
  const [timeInput, setTimeInput] = useState(() => toBjInput(Date.now()));
  const [numA, setNumA] = useState('1');
  const [numB, setNumB] = useState('1');
  const [throws, setThrows] = useState<number[]>(() => Array.from({ length: 6 }, () => Math.floor(Math.random() * 4)));

  let result: LiuyaoResult | null = null;
  let deltaT: DeltaTResult | null = null;
  let error = '';

  if (method === 'time') {
    const utcMs = fromBjInput(timeInput);
    if (!Number.isFinite(utcMs)) {
      error = '起卦时刻格式不对';
    } else {
      try {
        const r: LiuyaoFromSolarResult = liuyaoFromSolar(utcMs);
        result = r;
        deltaT = r.deltaT;
      } catch (e) {
        error = e instanceof Error ? e.message : String(e);
      }
    }
  } else if (method === 'number') {
    const a = Number(numA);
    const b = Number(numB);
    if (!Number.isInteger(a) || !Number.isInteger(b)) {
      error = '数字起卦的两个数都必须是整数';
    } else {
      try {
        result = liuyaoFromCast(castByNumbers(a, b));
      } catch (e) {
        error = e instanceof Error ? e.message : String(e);
      }
    }
  } else {
    try {
      result = liuyaoFromCast(castByCoins(throws));
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  }

  function randomThrows() {
    setThrows(Array.from({ length: 6 }, () => Math.floor(Math.random() * 4)));
  }

  async function doExport() {
    if (result === null) return;
    const payload: LiuyaoResult & { readonly deltaT?: DeltaTResult } = deltaT !== null ? { ...result, deltaT } : result;
    const env = exportLiuyao(
      payload,
      { containsPersonalData: false, fields: { method, ...(method === 'time' ? { utcMs: fromBjInput(timeInput) } : {}) } },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      onToast('导出校验失败：' + v.errors.join('；'));
      return;
    }
    const mode = await exportJsonSmart('luopan-liuyao-' + Date.now() + '.json', canonicalJson(env));
    onToast(mode === 'native' ? '已导出六爻装卦 JSON' : '已下载六爻装卦 JSON');
  }

  const movingSet = result !== null ? new Set(result.cast.movingLines) : new Set<number>();

  return (
    <>
      <div className="card" style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
        <span className="badge badge-ok">只做起卦与装卦</span>
        <span className="note-text">不做吉凶断言、不做卦辞爻辞解读、不做应期推断</span>
      </div>

      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">起卦方式</h3>
        </div>
        <div className="pill-row" style={{ marginBottom: 12 }}>
          <button type="button" className={`pill${method === 'time' ? ' active' : ''}`} onClick={() => setMethod('time')}>
            时间起卦
          </button>
          <button type="button" className={`pill${method === 'number' ? ' active' : ''}`} onClick={() => setMethod('number')}>
            数字起卦
          </button>
          <button type="button" className={`pill${method === 'coin' ? ' active' : ''}`} onClick={() => setMethod('coin')}>
            摇钱起卦
          </button>
        </div>

        {method === 'time' ? (
          <div className="form-grid">
            <label className="field">
              起卦时刻（北京时间）
              <input type="datetime-local" value={timeInput} onChange={(e) => setTimeInput(e.target.value)} />
            </label>
            <label className="field" style={{ justifyContent: 'flex-end' }}>
              &nbsp;
              <button type="button" className="btn btn-sm btn-subtle" onClick={() => setTimeInput(toBjInput(Date.now()))}>
                取当前时间
              </button>
            </label>
          </div>
        ) : null}

        {method === 'number' ? (
          <div className="form-grid">
            <label className="field">
              数一（上卦）
              <input type="number" step="1" value={numA} onChange={(e) => setNumA(e.target.value)} />
            </label>
            <label className="field">
              数二（下卦）
              <input type="number" step="1" value={numB} onChange={(e) => setNumB(e.target.value)} />
            </label>
          </div>
        ) : null}

        {method === 'coin' ? (
          <div>
            <div className="card-title-row">
              <span className="note-text">自初爻至上爻，每次选「背」的枚数（0-3）</span>
              <button type="button" className="btn btn-sm btn-subtle" onClick={randomThrows}>
                🎲 随机摇卦
              </button>
            </div>
            <div className="form-grid">
              {throws.map((backs, i) => (
                <label className="field" key={i}>
                  {POS_LABELS[i]}爻 · {COIN_YAO_NAMES[backs]}
                  <select
                    value={backs}
                    onChange={(e) => {
                      const next = [...throws];
                      next[i] = Number(e.target.value);
                      setThrows(next);
                    }}
                  >
                    <option value={0}>0 背 · 老阴（动）</option>
                    <option value={1}>1 背 · 少阳</option>
                    <option value={2}>2 背 · 少阴</option>
                    <option value={3}>3 背 · 老阳（动）</option>
                  </select>
                </label>
              ))}
            </div>
          </div>
        ) : null}
      </div>

      {error ? <div className="error-box">无法起卦：{error}</div> : null}

      {result !== null ? (
        <>
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">卦象</h3>
              <span className="badge badge-gold">动爻 {result.cast.movingLines.join('、') || '无'}</span>
            </div>
            <div className="hex-compare-grid">
              <HexBlock info={result.cast.original} movingSet={movingSet} label="本卦" />
              <HexBlock info={result.cast.changed} movingSet={new Set()} label="变卦" />
            </div>
            {method === 'time' && deltaT !== null ? (
              <p className="note-text" style={{ marginTop: 8 }}>
                起卦时刻 {fmtBj(fromBjInput(timeInput))}
              </p>
            ) : null}
          </div>

          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">装卦（京房纳甲）</h3>
              <span className="section-label font-serif">
                {result.installation.hexagramName} · {result.installation.palaceName}宫{result.installation.sequenceName}
              </span>
            </div>
            <div className="yao-table">
              <div className="yao-row yao-head">
                <span>六神</span>
                <span>六亲</span>
                <span>纳甲</span>
                <span>世应</span>
                <span>爻画</span>
              </div>
              {[...result.installation.lines].reverse().map((ln) => (
                <div className="yao-row" key={ln.position}>
                  <span className="yao-spirit">{ln.spirit ?? '—'}</span>
                  <span className="yao-rel">
                    {ln.relative}
                    {ln.hidden !== null ? (
                      <span className="yao-hidden">
                        伏 {ln.hidden.relative}
                        {ln.hidden.gan}
                        {ln.hidden.zhi}
                      </span>
                    ) : null}
                  </span>
                  <span className="yao-gz font-serif">
                    {ln.gan}
                    {ln.zhi}·{ln.element}
                  </span>
                  <span className="yao-mark">
                    {ln.isWorld ? '世' : ''}
                    {ln.isRespond ? '应' : ''}
                  </span>
                  <LineBar yang={ln.yinYang === '阳'} moving={ln.moving} />
                </div>
              ))}
            </div>
            <table className="kv-table" style={{ marginTop: 10 }}>
              <tbody>
                <tr>
                  <th>卦宫</th>
                  <td>
                    {result.installation.palaceName}宫（{result.installation.palaceElement}）· {result.installation.sequenceName}
                  </td>
                </tr>
                <tr>
                  <th>世 · 应</th>
                  <td className="tabular">
                    世 {result.installation.worldLine} 爻 · 应 {result.installation.respondLine} 爻
                  </td>
                </tr>
                {result.dayGanzhi !== null ? (
                  <tr>
                    <th>日干支</th>
                    <td className="tabular font-serif">
                      {result.dayGanzhi.stem}
                      {result.dayGanzhi.branch}
                    </td>
                  </tr>
                ) : null}
              </tbody>
            </table>
            {result.cast.method === 'coin' ? (
              <p className="note-text" style={{ marginTop: 8 }}>
                摇卦无唯一动爻时不做梅花体用；本卦为六爻纳甲装卦。
              </p>
            ) : null}
          </div>

          {result.meihua !== null ? (
            <div className="card">
              <div className="card-title-row">
                <h3 className="card-title">梅花体用互变</h3>
                <span className="section-label">单动爻</span>
              </div>
              <table className="kv-table">
                <tbody>
                  <tr>
                    <th>体卦</th>
                    <td className="font-serif">
                      {result.meihua.bodyTrigram.name}
                      {result.meihua.bodyTrigram.symbol}（{result.meihua.bodyTrigram.element}）
                    </td>
                  </tr>
                  <tr>
                    <th>用卦</th>
                    <td className="font-serif">
                      {result.meihua.useTrigram.name}
                      {result.meihua.useTrigram.symbol}（{result.meihua.useTrigram.element}）
                    </td>
                  </tr>
                  <tr>
                    <th>互卦</th>
                    <td className="font-serif">{result.meihua.mutual.name}</td>
                  </tr>
                  <tr>
                    <th>变卦</th>
                    <td className="font-serif">{result.meihua.changed.name}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          ) : null}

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
              📤 导出六爻装卦 JSON
            </button>
          </div>
        </>
      ) : null}
    </>
  );
}
