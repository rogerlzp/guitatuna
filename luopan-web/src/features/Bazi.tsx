import { useEffect, useState } from 'react';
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
import { CITIES } from '../lib/cities.ts';
import {
  loadBirthProfiles,
  saveBirthProfiles,
  type BirthProfile,
  type LocationState,
} from '../lib/appStore.ts';
import { deg, fmtBj, fmtSignedDeg, fromBjInput, pad, toBjInput } from '../lib/format.ts';
import { exportJsonSmart } from '../lib/nativeBridge.ts';

interface BaziProps {
  readonly location: LocationState;
  readonly profileVersion: number;
  readonly onToast: (msg: string) => void;
}

const STEM_COLORS: Record<string, string> = {
  甲: '#1D6F5A',
  乙: '#1D6F5A',
  丙: '#B8352B',
  丁: '#B8352B',
  戊: '#9A6B26',
  己: '#9A6B26',
  庚: '#64748B',
  辛: '#64748B',
  壬: '#2563EB',
  癸: '#2563EB',
};

function fmtWallClock(w: { year: number; month: number; day: number; hour: number; minute: number }): string {
  return w.year + '-' + pad(w.month) + '-' + pad(w.day) + ' ' + pad(w.hour) + ':' + pad(w.minute);
}

function PillarCard({ label, p }: { label: string; p: Pillar }) {
  const color = STEM_COLORS[p.stem] ?? 'var(--ink)';
  return (
    <div className="pillar-card">
      <div className="pillar-label">{label}</div>
      <div className="pillar-chars font-serif" style={{ color }}>
        <span>{p.stem}</span>
        <span>{p.branch}</span>
      </div>
      <div className="pillar-hidden">
        {p.hiddenStems.join(' ')}
      </div>
      {p.ambiguous ? (
        <span className="badge badge-warn" style={{ fontSize: '0.66rem', padding: '2px 5px' }}>
          近边界
        </span>
      ) : null}
    </div>
  );
}

export default function Bazi({ location, profileVersion, onToast }: BaziProps) {
  const [profiles, setProfiles] = useState<BirthProfile[]>(() => loadBirthProfiles());
  const [activeId, setActiveId] = useState<string | null>(() => loadBirthProfiles()[0]?.id ?? null);
  const initial = profiles[0] ?? null;

  const [input, setInput] = useState(() => (initial ? toBjInput(initial.utcMs) : toBjInput(Date.now())));
  const [longitude, setLongitude] = useState(initial ? initial.longitude : location.lon);
  const [label, setLabel] = useState(initial ? initial.label : '');
  const [timeBase, setTimeBase] = useState<TimeBase>('true-solar');
  const [yearBoundary, setYearBoundary] = useState<YearBoundary>('lichun');
  const [dayBoundary, setDayBoundary] = useState<DayBoundary>('midnight');
  const [lateZiStem, setLateZiStem] = useState<LateZiStem>('next-day');
  const [dayClock, setDayClock] = useState<DayBoundaryClock>('utc+8');
  const [showPro, setShowPro] = useState(false);

  // 外部清空本地数据时同步刷新
  useEffect(() => {
    const next = loadBirthProfiles();
    setProfiles(next);
    if (next.length === 0) setActiveId(null);
  }, [profileVersion]);

  const utcMs = fromBjInput(input);
  let result: BaziResult | null = null;
  let error = '';
  if (Number.isFinite(utcMs) && Number.isFinite(longitude)) {
    try {
      result = bazi(utcMs, longitude, {
        timeBase,
        yearBoundary,
        dayBoundary,
        lateZiStem,
        dayBoundaryClock: dayClock,
      });
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  } else {
    error = '生辰或经度格式不对';
  }

  function applyProfile(p: BirthProfile) {
    setActiveId(p.id);
    setInput(toBjInput(p.utcMs));
    setLongitude(p.longitude);
    setLabel(p.label);
  }

  function saveNewProfile() {
    if (!Number.isFinite(utcMs) || !Number.isFinite(longitude)) {
      onToast('请先填写有效的出生时刻与经度');
      return;
    }
    const cleanLabel = label.trim() || `档案 ${profiles.length + 1}`;
    const item: BirthProfile = {
      id: 'p-' + Date.now(),
      label: cleanLabel,
      utcMs,
      longitude,
    };
    const next = [item, ...profiles.filter((x) => x.id !== activeId)];
    setProfiles(next);
    setActiveId(item.id);
    saveBirthProfiles(next);
    onToast(`已将「${cleanLabel}」保存至本机`);
  }

  function deleteProfile(id: string) {
    const next = profiles.filter((x) => x.id !== id);
    setProfiles(next);
    saveBirthProfiles(next);
    if (activeId === id) {
      setActiveId(next[0]?.id ?? null);
    }
    onToast('已删除该本机档案');
  }

  async function doExport() {
    if (result === null) return;
    const env = exportBazi(
      result,
      {
        containsPersonalData: true,
        fields: { birthUtcMs: utcMs, birthLongitude: longitude, birthPlaceLabel: label },
      },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      onToast('导出校验失败：' + v.errors.join('；'));
      return;
    }
    const mode = await exportJsonSmart('luopan-bazi-' + utcMs + '.json', canonicalJson(env));
    onToast(
      mode === 'native'
        ? '已导出排盘 JSON（含个人生辰标记，请妥善保管）'
        : '已下载排盘 JSON（信封标记 containsPersonalData=true）',
    );
  }

  const ambiguousPillars =
    result !== null
      ? ([
          { name: '年柱', p: result.year },
          { name: '月柱', p: result.month },
          { name: '日柱', p: result.day },
          { name: '时柱', p: result.hour },
        ] as const).filter((x) => x.p.ambiguous)
      : [];

  return (
    <>
      {/* 隐私信任微条 */}
      <div className="card" style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
        <span className="badge badge-ok">🔒 生辰仅存本机 · 零上传零埋点</span>
        <span className="note-text">只做干支与真太阳时计算，不含吉凶断言</span>
      </div>

      {/* 本机档案切换栏 */}
      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">生辰与出生地</h3>
          <button type="button" className="btn btn-sm btn-primary" onClick={saveNewProfile}>
            + 保存档案到本机
          </button>
        </div>

        {profiles.length > 0 ? (
          <div className="pill-row" style={{ marginBottom: 12 }}>
            {profiles.map((p) => (
              <div key={p.id} style={{ display: 'inline-flex', alignItems: 'center', gap: 2 }}>
                <button
                  type="button"
                  className={`pill${activeId === p.id ? ' active' : ''}`}
                  onClick={() => applyProfile(p)}
                >
                  {p.label}
                </button>
                <button
                  type="button"
                  className="btn btn-sm btn-subtle"
                  style={{ padding: '4px 7px', borderRadius: 999 }}
                  aria-label={`删除 ${p.label}`}
                  onClick={() => deleteProfile(p.id)}
                >
                  ×
                </button>
              </div>
            ))}
          </div>
        ) : null}

        <div className="form-grid">
          <label className="field">
            出生时刻（北京时间）
            <input type="datetime-local" value={input} onChange={(e) => setInput(e.target.value)} />
          </label>
          <label className="field">
            出生地经度速选
            <select
              value=""
              onChange={(e) => {
                const c = CITIES.find((x) => x.name === e.target.value);
                if (c) setLongitude(c.lon);
              }}
            >
              <option value="">选择城市自动填经度…</option>
              {CITIES.map((c) => (
                <option key={`${c.name}-${c.region}`} value={c.name}>
                  {c.name}（东经 {c.lon.toFixed(2)}°）
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            精确经度（东经为正）
            <input
              type="number"
              step="0.0001"
              value={longitude}
              onChange={(e) => setLongitude(Number(e.target.value))}
            />
          </label>
          <label className="field">
            档案备注（仅存本机）
            <input
              type="text"
              value={label}
              onChange={(e) => setLabel(e.target.value)}
              placeholder="例如：本人 / 家人"
            />
          </label>
        </div>
      </div>

      {error ? <div className="error-box">无法排盘：{error}</div> : null}

      {result !== null ? (
        <>
          {/* 四柱展示主卡 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">四柱干支与藏干</h3>
              <span className="badge badge-gold">{result.conventions.timeBase}</span>
            </div>

            <div className="pillars-grid">
              <PillarCard label="年柱" p={result.year} />
              <PillarCard label="月柱" p={result.month} />
              <PillarCard label="日柱" p={result.day} />
              <PillarCard label="时柱" p={result.hour} />
            </div>

            {ambiguousPillars.length > 0 ? (
              <div className="warn-box" style={{ marginTop: 10 }}>
                {ambiguousPillars.map(({ name, p }) => (
                  <div key={name}>
                    {name}距交界仅{' '}
                    {p.boundaryGapSeconds === null ? '—' : deg(p.boundaryGapSeconds, 1) + ' 秒'}，
                    另一可能为 <strong>{p.alternative ? p.alternative.stem + p.alternative.branch : '—'}</strong>
                  </div>
                ))}
              </div>
            ) : null}
          </div>

          {/* 真太阳时换算透明条 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">真太阳时校正明细</h3>
              <span className="section-label font-serif">
                农历 {result.lunar.lunarYear}年{result.lunar.isLeapMonth ? '闰' : ''}
                {result.lunar.monthNumber}月{result.lunar.lunarDay}日
              </span>
            </div>

            <table className="kv-table">
              <tbody>
                <tr>
                  <th>排盘墙钟时间</th>
                  <td className="tabular">
                    <strong>{fmtWallClock(result.time.wallClock)}</strong>（{result.time.timeBase}）
                  </td>
                </tr>
                <tr>
                  <th>经度时差修正</th>
                  <td className="tabular">{fmtSignedDeg(result.time.longitudeCorrectionMinutes, 2)} 分钟</td>
                </tr>
                <tr>
                  <th>地球公转均时差</th>
                  <td className="tabular">{fmtSignedDeg(result.time.equationOfTimeMinutes, 2)} 分钟</td>
                </tr>
                <tr>
                  <th>总时间修正量</th>
                  <td className="tabular">
                    <strong>{fmtSignedDeg(result.time.totalCorrectionMinutes, 2)} 分钟</strong>
                  </td>
                </tr>
              </tbody>
            </table>

            <div style={{ marginTop: 12 }}>
              <button type="button" className="btn btn-primary" style={{ width: '100%' }} onClick={doExport}>
                📤 导出结构化排盘 JSON
              </button>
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

          {/* 折叠专业口径与边界详情 */}
          <div className="accordion">
            <button type="button" className="accordion-trigger" onClick={() => setShowPro((v) => !v)}>
              <span>⚙ 排盘口径切换、柱边界与 ΔT 核验</span>
              <span>{showPro ? '收起 ▴' : '展开 ▾'}</span>
            </button>

            {showPro ? (
              <div className="accordion-body">
                <div className="form-grid">
                  <label className="field">
                    时间基准
                    <select value={timeBase} onChange={(e) => setTimeBase(e.target.value as TimeBase)}>
                      <option value="true-solar">true-solar（真太阳时，默认）</option>
                      <option value="mean-solar">mean-solar（平太阳时）</option>
                      <option value="beijing">beijing（北京时间）</option>
                    </select>
                  </label>
                  <label className="field">
                    年界
                    <select value={yearBoundary} onChange={(e) => setYearBoundary(e.target.value as YearBoundary)}>
                      <option value="lichun">lichun（立春换年，默认）</option>
                      <option value="chunjie">chunjie（春节换年）</option>
                    </select>
                  </label>
                  <label className="field">
                    日界
                    <select value={dayBoundary} onChange={(e) => setDayBoundary(e.target.value as DayBoundary)}>
                      <option value="midnight">midnight（午夜换日，默认）</option>
                      <option value="zi-hour">zi-hour（23:00 换日）</option>
                    </select>
                  </label>
                  <label className="field">
                    晚子时天干
                    <select value={lateZiStem} onChange={(e) => setLateZiStem(e.target.value as LateZiStem)}>
                      <option value="next-day">next-day（按次日，默认）</option>
                      <option value="same-day">same-day（按当日）</option>
                    </select>
                  </label>
                  <label className="field">
                    农历日界时钟
                    <select value={dayClock} onChange={(e) => setDayClock(e.target.value as DayBoundaryClock)}>
                      <option value="utc+8">utc+8（默认）</option>
                      <option value="beijing-lmt">beijing-lmt</option>
                      <option value="historical">historical</option>
                    </select>
                  </label>
                </div>

                <div>
                  <div className="section-label" style={{ marginBottom: 4 }}>柱边界时刻</div>
                  <ul style={{ margin: 0, paddingLeft: 18, fontSize: '0.82rem' }} className="tabular">
                    {result.boundaries.map((b, i) => (
                      <li key={i} style={{ margin: '3px 0' }}>
                        {b.name}（{b.kind}）：
                        {b.utcMs === null ? '墙钟口径 ' + fmtBj(b.wallMs) : fmtBj(b.utcMs, true)}
                      </li>
                    ))}
                  </ul>
                </div>

                <table className="kv-table">
                  <tbody>
                    <tr><th>藏干顺序</th><td>{result.conventions.hiddenStemOrder}</td></tr>
                    <tr><th>中气归属</th><td>{result.conventions.zhongqiRule}</td></tr>
                    <tr><th>日干支公式</th><td>{result.conventions.dayGanzhiFormula}</td></tr>
                    <tr><th>年干支锚点</th><td>{result.conventions.yearGanzhiAnchor}</td></tr>
                    <tr><th>歧义阈值</th><td className="tabular">{result.conventions.ambiguitySeconds} 秒</td></tr>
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
