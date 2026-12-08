import { useState } from 'react';
import { sunTimes, sunHorizontal, analyzeFloorPlan, wallSunlight } from '@luopan/core';
import { deg, fmtBj } from '../lib/format.ts';

export default function Sunlight() {
  const today = new Date(Date.now() + 8 * 3600 * 1000);
  const [year, setYear] = useState(today.getUTCFullYear());
  const [month, setMonth] = useState(today.getUTCMonth() + 1);
  const [day, setDay] = useState(today.getUTCDate());
  const [lat, setLat] = useState(31.23);
  const [lon, setLon] = useState(121.47);
  const [zone, setZone] = useState(8);
  const [width, setWidth] = useState(10);
  const [depth, setDepth] = useState(8);
  const [north, setNorth] = useState(0);

  let out = null;
  let error = '';
  try {
    const times = sunTimes(year, month, day, lat, lon, { zoneOffsetHours: zone });
    const noon =
      times.solarNoonUtcMs === null ? null : sunHorizontal(times.solarNoonUtcMs, lat, lon);
    const plan = analyzeFloorPlan(
      [
        { x: 0, y: 0 },
        { x: width, y: 0 },
        { x: width, y: depth },
        { x: 0, y: depth },
      ],
      { northBearingDeg: north },
    );
    const walls = wallSunlight(plan.walls, year, month, day, lat, lon, {
      stepMinutes: 5,
      zoneOffsetHours: zone,
    });
    out = { times, noon, plan, walls };
  } catch (e) {
    error = e instanceof Error ? e.message : String(e);
  }

  return (
    <section>
      <h2>建筑日照</h2>
      <p className="note">
        只算几何受光：不考虑遮挡、窗洞大小与墙体厚度；采样步长 5 分钟，结果精度约 ±5 分钟。
      </p>

      <div className="grid">
        <label>
          年
          <input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} />
        </label>
        <label>
          月
          <input type="number" min="1" max="12" value={month} onChange={(e) => setMonth(Number(e.target.value))} />
        </label>
        <label>
          日
          <input type="number" min="1" max="31" value={day} onChange={(e) => setDay(Number(e.target.value))} />
        </label>
        <label>
          纬度
          <input type="number" step="0.0001" value={lat} onChange={(e) => setLat(Number(e.target.value))} />
        </label>
        <label>
          经度
          <input type="number" step="0.0001" value={lon} onChange={(e) => setLon(Number(e.target.value))} />
        </label>
        <label>
          时区偏移（小时）
          <input type="number" step="0.5" value={zone} onChange={(e) => setZone(Number(e.target.value))} />
        </label>
        <label>
          户型宽（米，图面 X）
          <input type="number" step="0.1" value={width} onChange={(e) => setWidth(Number(e.target.value))} />
        </label>
        <label>
          户型进深（米，图面 Y）
          <input type="number" step="0.1" value={depth} onChange={(e) => setDepth(Number(e.target.value))} />
        </label>
        <label>
          图面 +Y 所指方位（度，真北顺时针）
          <input type="number" step="1" value={north} onChange={(e) => setNorth(Number(e.target.value))} />
        </label>
      </div>

      {error ? <p className="error">无法计算：{error}</p> : null}

      {out !== null ? (
        <>
          <h3>日出日落</h3>
          <table className="kv">
            <tbody>
              <tr><th>日出</th><td>{out.times.polarDay ? '极昼' : out.times.polarNight ? '极夜' : fmtBj(out.times.sunriseUtcMs, true)}</td></tr>
              <tr><th>上中天</th><td>{fmtBj(out.times.solarNoonUtcMs, true)}</td></tr>
              <tr><th>日落</th><td>{fmtBj(out.times.sunsetUtcMs, true)}</td></tr>
              <tr>
                <th>昼长</th>
                <td>{out.times.dayLengthMinutes === null ? '—' : deg(out.times.dayLengthMinutes / 60, 2) + ' 小时'}</td>
              </tr>
              <tr>
                <th>上中天太阳位置</th>
                <td>
                  {out.noon === null
                    ? '—'
                    : '高度角 ' + deg(out.noon.altitudeDeg) + '°，方位角 ' + deg(out.noon.azimuthDeg) + '°'}
                </td>
              </tr>
              <tr>
                <th>ΔT</th>
                <td>
                  {deg(out.times.deltaT.seconds, 3)} 秒，来源 {out.times.deltaT.source}，
                  {out.times.deltaT.reliable ? '可靠' : '不可靠'}
                </td>
              </tr>
            </tbody>
          </table>

          <h3>户型与墙面受光</h3>
          <p className="note">
            面积 {deg(out.plan.areaSqm, 2)} ㎡，周长 {deg(out.plan.perimeterM, 2)} 米；
            多边形在图面坐标下为{out.plan.counterClockwise ? '逆时针' : '顺时针'}。
          </p>
          <table className="data">
            <thead>
              <tr><th>墙</th><th>朝向</th><th>外法线方位</th><th>长度</th><th>受光时长</th><th>受光时段</th></tr>
            </thead>
            <tbody>
              {out.walls.map((w) => {
                const wall = out.plan.walls[w.wallIndex];
                return (
                  <tr key={w.wallIndex}>
                    <td>{w.wallIndex + 1}</td>
                    <td>{w.facing}</td>
                    <td>{deg(w.outwardBearingDeg)}°</td>
                    <td>{wall === undefined ? '—' : deg(wall.lengthM, 2) + ' 米'}</td>
                    <td>{deg(w.sunlitHours, 2)} 小时</td>
                    <td>
                      {w.intervals.length === 0
                        ? '—'
                        : w.intervals.map((iv, i) => fmtBj(iv.startUtcMs) + ' ~ ' + fmtBj(iv.endUtcMs)).join('；')}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </>
      ) : null}
    </section>
  );
}
