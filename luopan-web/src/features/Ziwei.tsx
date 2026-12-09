import { useMemo, useState } from 'react';
import {
  ziweiFromSolar,
  ZIWEI_GLOSSARY,
  type ZiweiFromSolarResult,
  type ZiweiGender,
  type ZiweiPalace,
  type ZiweiStar,
  type ZiweiYearBoundary,
} from '@luopan/core';
import { fromBjInput, pad, toBjInput } from '../lib/format.ts';
import { loadBirthProfiles } from '../lib/appStore.ts';

interface ZiweiProps {
  readonly onToast: (msg: string) => void;
}

/** 命盘四垣：地支索引排布，-1 为中宫（2×2 合并） */
const BOARD: readonly (readonly number[])[] = [
  [5, 6, 7, 8],
  [4, -1, -1, 9],
  [3, -1, -1, 10],
  [2, 1, 0, 11],
];

function starLine(s: ZiweiStar) {
  return (
    <span className="zw-star" key={s.name}>
      <span>{s.name}</span>
      {s.mutagen !== null ? <span className="mut">{s.mutagen}</span> : null}
      {s.brightness ? <span className="br">{s.brightness}</span> : null}
    </span>
  );
}

function PalaceCell({ p, className, style }: { p: ZiweiPalace; className: string; style?: React.CSSProperties }) {
  return (
    <div className={className} style={style}>
      <div className="zw-head">
        <span>{p.name}</span>
        <span className="zw-gz font-serif">
          {p.heavenlyStem}
          {p.earthlyBranch}
        </span>
      </div>
      {p.decadal !== null ? (
        <div className="zw-decadal">
          大限 {p.decadal.range[0]}–{p.decadal.range[1]}
        </div>
      ) : null}
      <div className="zw-stars">
        {p.majorStars.length > 0 ? (
          p.majorStars.map(starLine)
        ) : (
          <span className="zw-star zw-empty">无主星</span>
        )}
      </div>
      {p.minorStars.length > 0 ? <div className="zw-minor">{p.minorStars.map(starLine)}</div> : null}
      {p.adjectiveStars.length > 0 ? (
        <div className="zw-adj">
          {p.adjectiveStars.map((s) => (
            <span key={s.name}>{s.name}</span>
          ))}
        </div>
      ) : null}
      {p.isSoulPalace || p.isBodyPalace ? (
        <div className="zw-tag">
          {p.isSoulPalace ? '命宫' : ''}
          {p.isSoulPalace && p.isBodyPalace ? ' · ' : ''}
          {p.isBodyPalace ? '身宫' : ''}
        </div>
      ) : null}
    </div>
  );
}

export default function Ziwei({ onToast }: ZiweiProps) {
  const profiles = useMemo(() => loadBirthProfiles(), []);
  const [input, setInput] = useState(() => toBjInput(profiles[0]?.utcMs ?? Date.now()));
  const [fixLeap, setFixLeap] = useState(true);
  const [yearBoundary, setYearBoundary] = useState<ZiweiYearBoundary>('chunjie');
  const [gender, setGender] = useState<ZiweiGender>('male');
  const [showGlossary, setShowGlossary] = useState(false);

  const utcMs = fromBjInput(input);
  let result: ZiweiFromSolarResult | null = null;
  let error = '';
  if (Number.isFinite(utcMs)) {
    try {
      result = ziweiFromSolar(utcMs, { fixLeap, yearBoundary, gender });
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  } else {
    error = '生辰格式不对';
  }

  // 运限表：按大限起运先后（虚岁升序）排列十二宫
  const decadalOrder = result === null
    ? []
    : [...result.palaces].sort((a, b) => (a.decadal?.range[0] ?? 0) - (b.decadal?.range[0] ?? 0));

  function applyProfile(id: string) {
    const p = profiles.find((x) => x.id === id);
    if (p) {
      setInput(toBjInput(p.utcMs));
      onToast(`已载入「${p.label}」`);
    }
  }

  return (
    <>
      <div className="card" style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
        <span className="badge badge-ok">🔒 生辰仅存本机 · 零上传</span>
        <span className="note-text">只做安星排盘，不做吉凶论断</span>
      </div>

      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">出生时刻</h3>
        </div>
        <div className="form-grid">
          {profiles.length > 0 ? (
            <label className="field">
              从本机档案载入
              <select value="" onChange={(e) => applyProfile(e.target.value)}>
                <option value="">选择档案…</option>
                {profiles.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.label}
                  </option>
                ))}
              </select>
            </label>
          ) : null}
          <label className="field">
            出生时刻（北京时间）
            <input type="datetime-local" value={input} onChange={(e) => setInput(e.target.value)} />
          </label>
          <label className="field">
            性别（定大限顺逆）
            <select value={gender} onChange={(e) => setGender(e.target.value as ZiweiGender)}>
              <option value="male">男</option>
              <option value="female">女</option>
            </select>
          </label>
          <label className="field">
            年干支换年
            <select value={yearBoundary} onChange={(e) => setYearBoundary(e.target.value as ZiweiYearBoundary)}>
              <option value="chunjie">春节换年（默认）</option>
              <option value="lichun">立春换年</option>
            </select>
          </label>
          <label className="field">
            闰月修正
            <select value={fixLeap ? 'on' : 'off'} onChange={(e) => setFixLeap(e.target.value === 'on')}>
              <option value="on">闰月前半月按本月、后半月按下月（默认）</option>
              <option value="off">不修正</option>
            </select>
          </label>
        </div>
        <p className="note-text" style={{ marginTop: 8 }}>
          23:00-24:00 按晚子时并入次日、时索引归子。
        </p>
      </div>

      {error ? <div className="error-box">无法排盘：{error}</div> : null}

      {result !== null ? (
        <>
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">命盘总览</h3>
              <span className="badge badge-gold">{result.fiveElementsClass.name}</span>
            </div>
            <table className="kv-table">
              <tbody>
                <tr>
                  <th>公历</th>
                  <td className="tabular">
                    {result.beijingDate.year}-{pad(result.beijingDate.month)}-{pad(result.beijingDate.day)}
                  </td>
                </tr>
                <tr>
                  <th>农历</th>
                  <td className="tabular">
                    {result.lunar.lunarYear}年{result.lunar.isLeapMonth ? '闰' : ''}
                    {result.lunar.monthNumber}月{result.lunar.lunarDay}日
                  </td>
                </tr>
                <tr>
                  <th>年干支</th>
                  <td className="tabular font-serif">
                    {result.conventions.yearStem}
                    {result.conventions.yearBranch}
                  </td>
                </tr>
                <tr>
                  <th>命宫</th>
                  <td className="font-serif">
                    {result.heavenlyStemOfSoul}
                    {result.earthlyBranchOfSoul}（命宫，寅起第 {result.soulIndex + 1} 位）
                  </td>
                </tr>
                <tr>
                  <th>五行局</th>
                  <td>{result.fiveElementsClass.name}（局数 {result.fiveElementsClass.value}）</td>
                </tr>
                <tr>
                  <th>命主 · 身主</th>
                  <td>
                    {result.soul} · {result.body}
                  </td>
                </tr>
                <tr>
                  <th>时辰</th>
                  <td className="tabular">
                    索引 {result.timeIndex}
                    {result.rawTimeIndex === 12 ? '（晚子时归次日）' : ''}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">十二宫 · 主星 / 辅星 / 杂曜</h3>
              <span className="section-label font-serif">寅起顺行</span>
            </div>
            <div className="zw-board">
              {BOARD.map((row, r) =>
                row.map((branchIdx, c) => {
                  if (branchIdx === -1) return null;
                  const palaceIndex = (((branchIdx - 2) % 12) + 12) % 12;
                  const p = result.palaces[palaceIndex];
                  const cls =
                    'zw-cell' +
                    (p.isSoulPalace ? ' soul' : '') +
                    (p.isBodyPalace ? ' body' : '');
                  return (
                    <PalaceCell
                      key={branchIdx}
                      p={p}
                      className={cls}
                      style={{ gridRow: r + 1, gridColumn: c + 1 }}
                    />
                  );
                }),
              )}
              <div className="zw-center" style={{ gridRow: '2 / 4', gridColumn: '2 / 4' }}>
                <div className="zw-center-title font-serif">{result.fiveElementsClass.name}</div>
                <div className="zw-center-row">
                  <span>命宫</span>
                  <strong className="font-serif">
                    {result.heavenlyStemOfSoul}
                    {result.earthlyBranchOfSoul}
                  </strong>
                </div>
                <div className="zw-center-row">
                  <span>命主</span>
                  <strong>{result.soul}</strong>
                </div>
                <div className="zw-center-row">
                  <span>身主</span>
                  <strong>{result.body}</strong>
                </div>
                <div className="zw-center-row">
                  <span>年干支</span>
                  <strong className="font-serif">
                    {result.conventions.yearStem}
                    {result.conventions.yearBranch}
                  </strong>
                </div>
              </div>
            </div>
          </div>

          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">大限 · 小限（虚岁区间）</h3>
              <span className="section-label">阳男阴女顺行 · 阴男阳女逆行</span>
            </div>
            <div className="zw-limit-wrap">
              <table className="zw-limit tabular">
                <thead>
                  <tr>
                    <th>宫位</th>
                    <th>大限</th>
                    <th>大限干支</th>
                    <th>小限虚岁</th>
                  </tr>
                </thead>
                <tbody>
                  {decadalOrder.map((p) => (
                    <tr key={p.index}>
                      <td className="font-serif">
                        {p.name}（{p.heavenlyStem}
                        {p.earthlyBranch}）
                      </td>
                      <td>
                        {p.decadal !== null ? `${p.decadal.range[0]}–${p.decadal.range[1]}` : '—'}
                      </td>
                      <td className="font-serif">
                        {p.decadal !== null ? `${p.decadal.heavenlyStem}${p.decadal.earthlyBranch}` : '—'}
                      </td>
                      <td>{p.yearlyAges.join('、')}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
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

          <div className="source-box">
            命盘仅列出十二宫、主星/辅星/杂曜、四化亮度，以及大限/小限的虚岁区间等安星与排限事实；本工具不做吉凶、格局或流年论断。
          </div>
        </>
      ) : null}

      <div className="accordion">
        <button type="button" className="accordion-trigger" onClick={() => setShowGlossary((v) => !v)}>
          <span>📖 盘面术语 · 点开看怎么算</span>
          <span>{showGlossary ? '收起 ▴' : '展开 ▾'}</span>
        </button>
        {showGlossary ? (
          <div className="accordion-body">
            <div className="glossary">
              {ZIWEI_GLOSSARY.map((g) => (
                <div className="glossary-item" key={g.term}>
                  <div className="glossary-term">{g.term}</div>
                  <div className="glossary-brief">{g.brief}</div>
                  <div className="glossary-how">怎么算：{g.how}</div>
                </div>
              ))}
            </div>
            <p className="note-text" style={{ marginTop: 10 }}>
              以上仅解释排盘算法与口径，不构成任何吉凶或运势判断。
            </p>
          </div>
        ) : null}
      </div>
    </>
  );
}
