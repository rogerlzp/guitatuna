import { useEffect, useState } from 'react';
import { sunTimes, sunHorizontal, analyzeFloorPlan, wallSunlight } from '@luopan/core';
import SunPathFloorplanSvg from '../components/SunPathFloorplanSvg.tsx';
import type { LocationState } from '../lib/appStore.ts';
import { deg, fmtTimeOnly } from '../lib/format.ts';

interface SunlightProps {
  readonly location: LocationState;
  readonly syncedBearing: number | null;
  readonly onOpenCityPicker: () => void;
}

export default function Sunlight({ location, syncedBearing, onOpenCityPicker }: SunlightProps) {
  const today = new Date(Date.now() + location.zone * 3600 * 1000);
  const currentYear = today.getUTCFullYear();
  const [year, setYear] = useState(currentYear);
  const [month, setMonth] = useState(today.getUTCMonth() + 1);
  const [day, setDay] = useState(today.getUTCDate());
  const [width, setWidth] = useState(10);
  const [depth, setDepth] = useState(8);
  const [north, setNorth] = useState(() => (syncedBearing !== null ? Math.round(syncedBearing) : 0));
  const [showFloorForm, setShowFloorForm] = useState(false);

  // 当用户从罗盘页点「同步算日照」跳转过来时，自动代入最新测得方位
  useEffect(() => {
    if (syncedBearing !== null) {
      setNorth(Math.round(syncedBearing));
    }
  }, [syncedBearing]);

  let out = null;
  let error = '';
  try {
    const times = sunTimes(year, month, day, location.lat, location.lon, {
      zoneOffsetHours: location.zone,
    });
    const noon =
      times.solarNoonUtcMs === null ? null : sunHorizontal(times.solarNoonUtcMs, location.lat, location.lon);
    const plan = analyzeFloorPlan(
      [
        { x: 0, y: 0 },
        { x: width, y: 0 },
        { x: width, y: depth },
        { x: 0, y: depth },
      ],
      { northBearingDeg: north },
    );
    const walls = wallSunlight(plan.walls, year, month, day, location.lat, location.lon, {
      stepMinutes: 5,
      zoneOffsetHours: location.zone,
    });
    out = { times, noon, plan, walls };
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

  return (
    <>
      {/* 城市与节气检验日快切 */}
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
          {/* 户型与太阳轨迹可视区 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">太阳轨迹与户型受光</h3>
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

            <SunPathFloorplanSvg
              plan={out.plan}
              walls={out.walls}
              year={year}
              month={month}
              day={day}
              lat={location.lat}
              lon={location.lon}
              zone={location.zone}
            />

            <div style={{ marginTop: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.82rem', marginBottom: 4 }}>
                <span>户型主向方位（图面 +Y 顺时针偏离真北）</span>
                <strong className="tabular" style={{ color: 'var(--vermilion)' }}>{north}°</strong>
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
              <button
                type="button"
                className="btn btn-sm btn-subtle"
                onClick={() => setShowFloorForm((v) => !v)}
              >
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
          </div>

          {/* 日出日落四格仪表卡 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">当日天文太阳时</h3>
              <span className="note-text tabular">
                正午高度角 {out.noon === null ? '—' : deg(out.noon.altitudeDeg, 1) + '°'}
              </span>
            </div>
            <div className="sub-metrics">
              <div className="metric-box">
                <div className="label">日出</div>
                <div className="value tabular">
                  {out.times.polarDay ? '极昼' : out.times.polarNight ? '极夜' : fmtTimeOnly(out.times.sunriseUtcMs)}
                </div>
                <div className="sub">上中天 {fmtTimeOnly(out.times.solarNoonUtcMs)}</div>
              </div>
              <div className="metric-box">
                <div className="label">日落 · 昼长</div>
                <div className="value tabular">
                  {out.times.polarDay ? '极昼' : out.times.polarNight ? '极夜' : fmtTimeOnly(out.times.sunsetUtcMs)}
                </div>
                <div className="sub tabular">
                  昼长 {out.times.dayLengthMinutes === null ? '—' : deg(out.times.dayLengthMinutes / 60, 2) + ' 小时'}
                </div>
              </div>
            </div>
          </div>

          {/* 四面墙受光条形进度卡 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">四面外墙采光时长</h3>
              <span className="note-text">步长 5 分钟</span>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              {out.walls.map((w) => {
                const wall = out.plan.walls[w.wallIndex];
                const pct = Math.min(100, (w.sunlitHours / 14) * 100);
                return (
                  <div key={w.wallIndex} className="card-subtle">
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 8 }}>
                      <div>
                        <strong>{w.wallIndex + 1} 号墙 · 朝{w.facing}</strong>
                        <span className="note-text tabular" style={{ marginLeft: 6 }}>
                          （{deg(w.outwardBearingDeg, 0)}° · {wall ? deg(wall.lengthM, 1) + 'm' : ''}）
                        </span>
                      </div>
                      <strong className="tabular" style={{ color: 'var(--vermilion)' }}>
                        {deg(w.sunlitHours, 2)} 小时
                      </strong>
                    </div>

                    <div className="wall-bar-track">
                      <div className="wall-bar-fill" style={{ width: `${pct}%` }} />
                    </div>

                    <div className="note-text tabular">
                      {w.intervals.length === 0
                        ? '全天无几何直射受光'
                        : '受光时段：' +
                          w.intervals.map((iv) => fmtTimeOnly(iv.startUtcMs) + ' ~ ' + fmtTimeOnly(iv.endUtcMs)).join('，')}
                    </div>
                  </div>
                );
              })}
            </div>

            <p className="note-text" style={{ marginTop: 10 }}>
              声明：仅计算太阳几何方位受光时长，未计入相邻楼栋遮挡、窗洞尺寸与玻璃透射率。
            </p>
          </div>
        </>
      ) : null}
    </>
  );
}
