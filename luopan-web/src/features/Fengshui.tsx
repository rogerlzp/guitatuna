import { useMemo, useState } from 'react';
import {
  analyzeFloorPlan,
  bazhaiReading,
  environmentNotes,
  floorPlanSectors,
  glossaryByCategory,
  glossaryEntry,
  sunPath,
  wallSectors,
  xuanKongChart,
  type BazhaiGender,
  type GlossaryCategory,
  type GlossaryEntry,
} from '@luopan/core';
import FengshuiRadialSvg from '../components/FengshuiRadialSvg.tsx';
import type { LocationState } from '../lib/appStore.ts';
import { deg } from '../lib/format.ts';

interface FengshuiProps {
  readonly location: LocationState;
  readonly syncedBearing: number | null;
  readonly onOpenCityPicker: () => void;
}

const GLOSSARY_CATEGORIES: readonly GlossaryCategory[] = ['望气', '方位几何', '八宅', '玄空'];

// 玄空九宫格显示序（洛书布局）：巽 离 坤 / 震 中 兑 / 艮 坎 乾
const XUANKONG_GRID: readonly string[] = ['巽', '离', '坤', '震', '中', '兑', '艮', '坎', '乾'];

export default function Fengshui({ location, syncedBearing, onOpenCityPicker }: FengshuiProps) {
  const today = new Date(Date.now() + location.zone * 3600 * 1000);
  const currentYear = today.getUTCFullYear();
  const [year, setYear] = useState(currentYear);
  const [month, setMonth] = useState(today.getUTCMonth() + 1);
  const [day, setDay] = useState(today.getUTCDate());
  const [width, setWidth] = useState(10);
  const [depth, setDepth] = useState(8);
  const [north, setNorth] = useState(() => (syncedBearing !== null ? Math.round(syncedBearing) : 0));
  const [showFloorForm, setShowFloorForm] = useState(false);

  // 环境-行为提示：主采光面朝向 + 可选人均面积
  const [glazing, setGlazing] = useState(180);
  const [withOccupants, setWithOccupants] = useState(false);
  const [occupants, setOccupants] = useState(2);

  // 命卦（可选）
  const [useMing, setUseMing] = useState(false);
  const [birthYear, setBirthYear] = useState(1990);
  const [gender, setGender] = useState<BazhaiGender>('male');

  // 术语
  const [glossaryOpen, setGlossaryOpen] = useState(false);
  const [activeTerm, setActiveTerm] = useState<string | null>(null);

  let out = null;
  let error = '';
  try {
    const plan = analyzeFloorPlan(
      [
        { x: 0, y: 0 },
        { x: width, y: 0 },
        { x: width, y: depth },
        { x: 0, y: depth },
      ],
      { northBearingDeg: north },
    );
    const sectors = floorPlanSectors(plan.points, { northBearingDeg: north });
    const sp = sunPath(year, month, day, location.lat, location.lon, {
      stepMinutes: 30,
      zoneOffsetHours: location.zone,
    });
    const walls = wallSectors(plan.walls);
    const bazhai = bazhaiReading(north, useMing ? { birthYear, gender } : {});
    const xuankong = xuanKongChart(north, year);
    const env = environmentNotes({
      sunPath: sp,
      glazingBearingDeg: glazing,
      ...(withOccupants
        ? { room: { widthM: width, depthM: depth }, occupants: Math.max(1, occupants) }
        : {}),
    });
    out = { plan, sectors, sp, walls, bazhai, xuankong, env };
  } catch (e) {
    error = e instanceof Error ? e.message : String(e);
  }

  const quickDates = [
    { label: '今日', m: today.getUTCMonth() + 1, d: today.getUTCDate() },
    { label: '冬至 12/21', m: 12, d: 21 },
    { label: '春分 3/20', m: 3, d: 20 },
    { label: '夏至 6/21', m: 6, d: 21 },
    { label: '秋分 9/23', m: 9, d: 23 },
  ];

  const activeEntry: GlossaryEntry | null = useMemo(() => {
    if (activeTerm === null) return null;
    try {
      return glossaryEntry(activeTerm);
    } catch {
      return null;
    }
  }, [activeTerm]);

  return (
    <>
      {/* 输入 */}
      <div className="card" style={{ padding: '10px 12px' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, marginBottom: 8 }}>
          <button type="button" className="pill ghost" onClick={onOpenCityPicker}>
            📍 {location.cityName}（{location.lat.toFixed(2)}°N）
          </button>
          <span className="tabular section-label">
            {year}-{String(month).padStart(2, '0')}-{String(day).padStart(2, '0')}
          </span>
        </div>
        <div className="pill-row">
          {quickDates.map((q) => {
            const active = month === q.m && day === q.d;
            return (
              <button
                key={q.label}
                type="button"
                className={`pill${active ? ' active' : ''}`}
                onClick={() => {
                  setYear(currentYear);
                  setMonth(q.m);
                  setDay(q.d);
                }}
              >
                {q.label}
              </button>
            );
          })}
        </div>
      </div>

      {error ? <div className="error-box">无法计算：{error}</div> : null}

      {out !== null ? (
        <>
          {/* 实测图 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">立极点 · 八宫 · 当日太阳轨迹</h3>
              {syncedBearing !== null ? (
                <button
                  type="button"
                  className="badge badge-gold"
                  style={{ border: 'none', cursor: 'pointer' }}
                  onClick={() => setNorth(Math.round(syncedBearing))}
                >
                  代入罗盘 {syncedBearing.toFixed(0)}°
                </button>
              ) : null}
            </div>

            <FengshuiRadialSvg plan={out.plan} sectors={out.sectors} sunPath={out.sp} anchors={[]} />

            <div style={{ marginTop: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.82rem', marginBottom: 4 }}>
                <span>坐山方位（真北，坐北朝南即 0°）</span>
                <strong className="tabular" style={{ color: 'var(--vermilion)' }}>
                  {north}° / 向 {((north + 180) % 360)}°
                </strong>
              </div>
              <input
                type="range"
                min={0}
                max={359}
                value={north}
                onChange={(e) => setNorth(Number(e.target.value))}
                style={{ width: '100%', accentColor: 'var(--vermilion)' }}
              />
            </div>

            <div style={{ marginTop: 8, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span className="note-text tabular">
                户型 {width}m × {depth}m · 面积 {deg(out.plan.areaSqm, 1)}㎡
              </span>
              <button type="button" className="btn btn-sm btn-subtle" onClick={() => setShowFloorForm((v) => !v)}>
                {showFloorForm ? '收起尺寸' : '修改尺寸与日期'}
              </button>
            </div>

            {showFloorForm ? (
              <div className="form-grid" style={{ marginTop: 10, paddingTop: 10, borderTop: '1px solid var(--border)' }}>
                <label className="field">
                  户型宽（米）
                  <input type="number" step="0.5" min="1" value={width} onChange={(e) => setWidth(Math.max(1, Number(e.target.value) || 1))} />
                </label>
                <label className="field">
                  户型进深（米）
                  <input type="number" step="0.5" min="1" value={depth} onChange={(e) => setDepth(Math.max(1, Number(e.target.value) || 1))} />
                </label>
                <label className="field">
                  年
                  <input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} />
                </label>
                <label className="field">
                  月
                  <input type="number" min="1" max="12" value={month} onChange={(e) => setMonth(Number(e.target.value))} />
                </label>
                <label className="field">
                  日
                  <input type="number" min="1" max="31" value={day} onChange={(e) => setDay(Number(e.target.value))} />
                </label>
              </div>
            ) : null}

            <p className="note-text" style={{ marginTop: 10 }}>
              立极点取户型面积形心；八宫每 45°、二十四山每 15°，自真北顺时针，起含止不含。
              传统另有取外接矩形中心、以门位立极等做法，本引擎只实现形心一种。
            </p>
          </div>

          {/* 望气（可测的那一半） */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">天光（望气可测的部分）</h3>
              <span className="note-text">步长 30 分钟</span>
            </div>
            <div className="sub-metrics">
              <div className="metric-box">
                <div className="label">昼长</div>
                <div className="value tabular">
                  {out.sp.polarDay ? '极昼' : out.sp.polarNight ? '极夜' : deg(out.sp.daylightMinutes / 60, 2) + ' 时'}
                </div>
                <div className="sub tabular">采样 {out.sp.samples.length} 点</div>
              </div>
              <div className="metric-box">
                <div className="label">正午高度角</div>
                <div className="value tabular">{deg(out.sp.noonAltitudeDeg, 1)}°</div>
                <div className="sub tabular">全天最高 {deg(out.sp.maxAltitudeDeg, 1)}°</div>
              </div>
            </div>
            <p className="note-text" style={{ marginTop: 10 }}>
              只算太阳几何轨迹与昼长（高度角 &gt; −0.833° 的时长），不含云量、周边遮挡与地表反射等实际照度因素；
              「气」的吉凶含义不在本引擎输出之列。
            </p>
          </div>

          {/* 环境-行为提示（可测量的量 + 公开机理） */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">环境-行为提示</h3>
              <span className="note-text">建筑物理 · 环境心理学</span>
            </div>

            <div style={{ marginBottom: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.82rem', marginBottom: 4 }}>
                <span>主采光面（窗）朝向（真北）</span>
                <strong className="tabular" style={{ color: 'var(--vermilion)' }}>{glazing}°</strong>
              </div>
              <input
                type="range"
                min={0}
                max={359}
                value={glazing}
                onChange={(e) => setGlazing(Number(e.target.value))}
                style={{ width: '100%', accentColor: 'var(--vermilion)' }}
              />
              <div className="pill-row" style={{ marginTop: 6 }}>
                <button type="button" className="pill ghost" onClick={() => setGlazing((north + 180) % 360)}>
                  对齐向首（{(north + 180) % 360}°）
                </button>
                <button
                  type="button"
                  className={`pill${withOccupants ? ' active' : ''}`}
                  onClick={() => setWithOccupants((v) => !v)}
                >
                  {withOccupants ? '关闭人均面积' : '加算人均面积'}
                </button>
              </div>
              {withOccupants ? (
                <label className="field" style={{ marginTop: 8 }}>
                  常用人数
                  <input
                    type="number"
                    min="1"
                    value={occupants}
                    onChange={(e) => setOccupants(Math.max(1, Number(e.target.value) || 1))}
                  />
                </label>
              ) : null}
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {out.env.notes.map((n) => (
                <div key={n.id} className="card-subtle">
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 8 }}>
                    <strong>{n.topic}</strong>
                    <span className={`badge${n.evidenceLevel === '强' ? ' badge-gold' : ''}`}>
                      证据 {n.evidenceLevel}
                    </span>
                  </div>
                  <div className="note-text" style={{ marginTop: 4 }}>{n.finding}</div>
                  <div style={{ marginTop: 4, fontSize: '0.86rem', lineHeight: 1.6 }}>{n.implication}</div>
                  <div className="note-text" style={{ marginTop: 4 }}>机理：{n.mechanism}</div>
                  <div className="note-text" style={{ marginTop: 2 }}>来源：{n.source}</div>
                </div>
              ))}
            </div>

            <p className="note-text" style={{ marginTop: 10 }}>{out.env.boundary}</p>
          </div>

          {/* 墙面朝宫 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">各外墙所朝宫位</h3>
              <span className="note-text">按外法线方位角</span>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {out.walls.map((w) => {
                const wall = out.plan.walls[w.wallIndex];
                return (
                  <div key={w.wallIndex} className="card-subtle" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 8 }}>
                    <span>
                      <strong>{w.wallIndex + 1} 号墙 · 朝{w.facing}</strong>
                      <span className="note-text tabular" style={{ marginLeft: 6 }}>
                        （{deg(w.outwardBearingDeg, 0)}° · {wall ? deg(wall.lengthM, 1) + 'm' : ''}）
                      </span>
                    </span>
                    <strong className="tabular" style={{ color: 'var(--vermilion)' }}>
                      {w.palace}宫 · {w.mountain}山
                    </strong>
                  </div>
                );
              })}
            </div>
          </div>

          {/* 八宅排盘（只排盘） */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">八宅排盘（只列星位）</h3>
              <span className="badge badge-gold">
                坐{out.bazhai.zhai.sittingMountain} · {out.bazhai.zhai.palace}宅
              </span>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
              <span className="note-text">
                向 {deg(out.bazhai.zhai.facingBearingDeg, 0)}° · {out.bazhai.zhai.group === 'east' ? '东四' : '西四'}
              </span>
              <button type="button" className="btn btn-sm btn-subtle" onClick={() => setUseMing((v) => !v)}>
                {useMing ? '关闭命卦' : '加算命卦'}
              </button>
            </div>

            {useMing ? (
              <div className="form-grid" style={{ marginBottom: 10 }}>
                <label className="field">
                  出生年（干支年，立春为界）
                  <input type="number" value={birthYear} onChange={(e) => setBirthYear(Number(e.target.value))} />
                </label>
                <label className="field">
                  性别
                  <select value={gender} onChange={(e) => setGender(e.target.value as BazhaiGender)}>
                    <option value="male">男</option>
                    <option value="female">女</option>
                  </select>
                </label>
              </div>
            ) : null}

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 8 }}>
              {out.bazhai.zhaiYouNian.map((e) => (
                <div key={e.palace} className="card-subtle" style={{ textAlign: 'center', padding: '8px 4px' }}>
                  <div style={{ fontSize: '0.8rem', color: 'var(--ink-muted)' }}>{e.palace}宫</div>
                  <div className="font-serif" style={{ fontWeight: 700 }}>{e.star}</div>
                </div>
              ))}
            </div>

            {useMing && out.bazhai.ming !== null ? (
              <div style={{ marginTop: 12, paddingTop: 10, borderTop: '1px solid var(--border)' }}>
                <div className="note-text" style={{ marginBottom: 8 }}>
                  命卦：{out.bazhai.ming.palace}（{out.bazhai.ming.group === 'east' ? '东四命' : '西四命'}）· 洛书数 {out.bazhai.ming.number}
                  {out.bazhai.ming.viaFive ? '（五黄寄宫）' : ''}
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 8 }}>
                  {(out.bazhai.mingYouNian ?? []).map((e) => (
                    <div key={e.palace} className="card-subtle" style={{ textAlign: 'center', padding: '8px 4px' }}>
                      <div style={{ fontSize: '0.8rem', color: 'var(--ink-muted)' }}>{e.palace}宫</div>
                      <div className="font-serif" style={{ fontWeight: 700 }}>{e.star}</div>
                    </div>
                  ))}
                </div>
              </div>
            ) : null}

            <p className="note-text" style={{ marginTop: 10 }}>
              「伏位／生气／天医／延年／祸害／六煞／五鬼／绝命」只是该体系的星名；本引擎只输出「某宫落某星」，
              不解释其吉凶含义，也不据此给布局建议。
            </p>
          </div>

          {/* 玄空排盘（只排盘） */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">玄空飞星 · 下卦（只列星位）</h3>
              <span className="badge badge-gold">
                {out.xuankong.yun.number}运（{out.xuankong.yun.startYear}–{out.xuankong.yun.endYear}）
              </span>
            </div>

            <div className="note-text" style={{ marginBottom: 8 }}>
              坐{out.xuankong.sittingMountain}（{deg(out.xuankong.sittingBearingDeg, 0)}°）·
              向{out.xuankong.facingMountain}（{deg(out.xuankong.facingBearingDeg, 0)}°）
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 6 }}>
              {XUANKONG_GRID.map((name) => {
                const cell = out.xuankong.palaces.find((p) => p.palace === name);
                if (!cell) return null;
                return (
                  <div key={name} className="card-subtle" style={{ textAlign: 'center', padding: '8px 4px' }}>
                    <div style={{ fontSize: '0.78rem', color: 'var(--ink-muted)' }}>{name === '中' ? '中宫' : name + '宫'}</div>
                    <div className="tabular" style={{ fontWeight: 700, fontSize: '1.05rem' }}>
                      {cell.mountainStar === null ? '—' : cell.mountainStar}
                      <span style={{ opacity: 0.4, margin: '0 3px' }}>|</span>
                      {cell.yunStar}
                      <span style={{ opacity: 0.4, margin: '0 3px' }}>|</span>
                      {cell.waterStar === null ? '—' : cell.waterStar}
                    </div>
                    <div style={{ fontSize: '0.68rem', color: 'var(--ink-muted)' }}>山·运·向</div>
                  </div>
                );
              })}
            </div>
            <div className="note-text" style={{ marginTop: 6 }}>
              顺逆：山星{out.xuankong.mountainForward === null ? '未定' : out.xuankong.mountainForward ? '顺飞' : '逆飞'} ·
              向星{out.xuankong.waterForward === null ? '未定' : out.xuankong.waterForward ? '顺飞' : '逆飞'}
            </div>

            {out.xuankong.notes.length > 0 ? (
              <div className="note-text" style={{ marginTop: 6 }}>
                {out.xuankong.notes.map((n) => (
                  <div key={n}>· {n}</div>
                ))}
              </div>
            ) : null}

            <p className="note-text" style={{ marginTop: 10 }}>
              仅下卦（正向）：不做兼向替卦，也不裁定五黄入中的顺逆；只输出「某宫某星」，不作旺衰吉凶评断。
              玄空的「山星管人丁、向星管财」等说法属该体系的解释，本引擎不采用。
            </p>
          </div>

          {/* 术语史 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">风水术语史</h3>
              <button type="button" className="btn btn-sm btn-subtle" onClick={() => setGlossaryOpen((v) => !v)}>
                {glossaryOpen ? '收起' : `展开 ${GLOSSARY_CATEGORIES.reduce((a, c) => a + glossaryByCategory(c).length, 0)} 条`}
              </button>
            </div>
            <p className="note-text">
              词条只作历史与体系内的规则性释义，不评断吉凶旺衰，也不给布局建议。
            </p>

            {glossaryOpen ? (
              <div style={{ marginTop: 8 }}>
                {GLOSSARY_CATEGORIES.map((cat) => (
                  <div key={cat} style={{ marginBottom: 10 }}>
                    <div className="section-label" style={{ marginBottom: 6 }}>{cat}</div>
                    <div className="pill-row">
                      {glossaryByCategory(cat).map((e) => (
                        <button
                          key={e.id}
                          type="button"
                          className={`pill${activeTerm === e.id ? ' active' : ''}`}
                          onClick={() => setActiveTerm((v) => (v === e.id ? null : e.id))}
                        >
                          {e.term}
                        </button>
                      ))}
                    </div>
                  </div>
                ))}

                {activeEntry !== null ? (
                  <div className="card-subtle" style={{ marginTop: 6 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 8 }}>
                      <strong className="font-serif">{activeEntry.term}</strong>
                      <span className="badge">{activeEntry.category}</span>
                    </div>
                    {activeEntry.aliases.length > 0 ? (
                      <div className="note-text">又称：{activeEntry.aliases.join('、')}</div>
                    ) : null}
                    <p style={{ marginTop: 6, fontSize: '0.86rem', lineHeight: 1.6 }}>{activeEntry.summary}</p>
                    <div className="note-text">出处：{activeEntry.provenance}</div>
                    <div className="note-text" style={{ marginTop: 4 }}>边界：{activeEntry.boundary}</div>
                  </div>
                ) : null}
              </div>
            ) : null}
          </div>

          <div className="card">
            <p className="note-text">
              本页把「望气 / 风水布局」拆成可核对的三层：① 方位几何（立极点、八宫归属）
              ② 环境测量（太阳轨迹与昼长）③ 合并实测图。八宅 / 玄空部分只输出排盘事实与术语史；
              「环境-行为提示」只把已测量的量与公开的建筑物理、环境心理机理对应，并把每条提示标注证据等级，
              <strong>不含吉凶旺衰断言、不给布局指令，也不构成健康或医疗建议</strong>。
            </p>
          </div>
        </>
      ) : null}
    </>
  );
}
