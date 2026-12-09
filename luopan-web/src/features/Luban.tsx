import { useState } from 'react';
import {
  lubanMeasure,
  rulerDefinition,
  exportLuban,
  canonicalJson,
  validateExport,
  RULERS,
  type RulerSystemId,
  type LubanMeasureResult,
} from '@luopan/core';
import { exportJsonSmart } from '../lib/nativeBridge.ts';

interface LubanProps {
  readonly onToast: (msg: string) => void;
}

function fmtMm(v: number): string {
  return v.toFixed(2) + ' mm';
}

export default function Luban({ onToast }: LubanProps) {
  const [measured, setMeasured] = useState('1000');
  const [ruler, setRuler] = useState<RulerSystemId>('luban');
  const [school, setSchool] = useState<string>(rulerDefinition('luban').defaultSchool);

  const def = rulerDefinition(ruler);
  const mm = Number(measured);
  let result: LubanMeasureResult | null = null;
  let error = '';
  if (!Number.isFinite(mm) || mm < 0) {
    error = '请输入不小于 0 的长度（毫米）';
  } else {
    try {
      result = lubanMeasure(mm, { ruler, school });
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  }

  function changeRuler(next: RulerSystemId) {
    setRuler(next);
    setSchool(rulerDefinition(next).defaultSchool);
  }

  async function doExport() {
    if (result === null) return;
    const env = exportLuban(
      result,
      { containsPersonalData: false, fields: { measuredMm: mm, ruler, school } },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      onToast('导出校验失败：' + v.errors.join('；'));
      return;
    }
    const mode = await exportJsonSmart('luopan-luban-' + mm + '.json', canonicalJson(env));
    onToast(mode === 'native' ? '已导出鲁班尺换算 JSON' : '已下载鲁班尺换算 JSON');
  }

  return (
    <>
      <div className="card" style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
        <span className="badge badge-ok">只做长度与刻度换算</span>
        <span className="note-text">只输出所落刻度事实，不对尺寸作吉凶判断</span>
      </div>

      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">待测长度与尺制</h3>
        </div>
        <div className="form-grid">
          <label className="field">
            长度（毫米）
            <input
              type="number"
              step="1"
              min="0"
              value={measured}
              onChange={(e) => setMeasured(e.target.value)}
            />
          </label>
          <label className="field">
            尺制
            <select value={ruler} onChange={(e) => changeRuler(e.target.value as RulerSystemId)}>
              {RULERS.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.name}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            门派尺长
            <select value={school} onChange={(e) => setSchool(e.target.value)}>
              {def.schools.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </select>
          </label>
        </div>
        {Number.isFinite(mm) && mm >= 0 ? (
          <p className="note-text" style={{ marginTop: 8 }}>
            折合 {(mm / 10).toFixed(2)} 厘米；当前门派尺长{' '}
            {def.schools.find((s) => s.id === school)?.lengthMm ?? '—'} mm。
          </p>
        ) : null}
      </div>

      {error ? <div className="error-box">{error}</div> : null}

      {result !== null ? (
        <>
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">所落刻度</h3>
              <span className="badge badge-gold">
                {result.hit.mark} · {result.hit.subMark}
              </span>
            </div>
            <table className="kv-table">
              <tbody>
                <tr>
                  <th>尺制</th>
                  <td>{result.rulerName}</td>
                </tr>
                <tr>
                  <th>门派</th>
                  <td>
                    {result.schoolName}（尺长 {result.lengthMm} mm）
                  </td>
                </tr>
                <tr>
                  <th>完整循环数</th>
                  <td className="tabular">
                    {result.cycles} 圈，余 {fmtMm(result.remainderMm)}
                  </td>
                </tr>
                <tr>
                  <th>所落大格</th>
                  <td>
                    {result.hit.mark}（第 {result.hit.segmentIndex + 1} 格）
                  </td>
                </tr>
                <tr>
                  <th>所落小格</th>
                  <td>{result.hit.subMark}</td>
                </tr>
                <tr>
                  <th>大格区间</th>
                  <td className="tabular">
                    {fmtMm(result.hit.segmentStartMm)} – {fmtMm(result.hit.segmentEndMm)}
                  </td>
                </tr>
                <tr>
                  <th>小格区间</th>
                  <td className="tabular">
                    {fmtMm(result.hit.subStartMm)} – {fmtMm(result.hit.subEndMm)}
                  </td>
                </tr>
                <tr>
                  <th>格内偏移</th>
                  <td className="tabular">
                    距大格起点 {fmtMm(result.hit.offsetInSegmentMm)}；距小格起点 {fmtMm(result.hit.offsetInSubMm)}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>

          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">刻度尺</h3>
              <span className="section-label">一个循环 {result.lengthMm} mm</span>
            </div>
            <div className="ruler-big-row" style={{ gridTemplateColumns: `repeat(${def.segments.length}, 1fr)` }}>
              {def.segments.map((seg, i) => (
                <div key={seg.mark + i} className={'ruler-big' + (i === result.hit.segmentIndex ? ' hit' : '')}>
                  {seg.mark}
                </div>
              ))}
            </div>
            <div className="ruler-sub-row">
              {def.segments[result.hit.segmentIndex].subMarks.map((sub, i) => (
                <div key={sub + i} className={'ruler-sub' + (i === result.hit.subIndex ? ' hit' : '')}>
                  {sub}
                </div>
              ))}
            </div>
            <p className="note-text" style={{ marginTop: 8 }}>
              高亮格为待测长度所落之处；「{result.hit.mark}」「{result.hit.subMark}」等为传统刻度名，非吉凶判断。
            </p>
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
              📤 导出鲁班尺换算 JSON
            </button>
          </div>
        </>
      ) : null}
    </>
  );
}
